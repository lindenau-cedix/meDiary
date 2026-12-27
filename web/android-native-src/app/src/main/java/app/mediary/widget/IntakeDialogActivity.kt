package app.mediary.widget

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import app.mediary.MainActivity
import app.mediary.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Calendar
import java.util.Date
import android.text.format.DateFormat as AndroidDateFormat

/**
 * The dialog a widget tap opens: date and time (prefilled with now) and the
 * dosage (prefilled with the substance's dose from DEFAULTS.md). Saving
 * creates the intake with `POST /api/intakes`; nothing is sent before.
 *
 * The default dose is refreshed from the API when the dialog opens, because
 * DEFAULTS.md can change after the widget was placed. If the server cannot
 * be reached, the dose stored with the widget is used.
 */
class IntakeDialogActivity : AppCompatActivity() {

    private var widgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID
    private var binding: SampleWidgetPrefs.Binding? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /** The moment the entry will get; starts at "now". */
    private val moment: Calendar = Calendar.getInstance()

    private lateinit var dateButton: Button
    private lateinit var timeButton: Button
    private lateinit var amountField: EditText
    private lateinit var statusLine: TextView
    private lateinit var saveButton: Button

    /** The dose shown when the dialog opened; replaced by a fresh one unless edited. */
    private var shownDose: String = ""
    private var doseEdited: Boolean = false
    private var saving: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_intake_dialog)

        widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val b = SampleWidgetPrefs.read(this, widgetId)
        if (b == null) {
            Toast.makeText(this, R.string.widget_toast_no_binding, Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        binding = b
        title = b.substanceName
        findViewById<TextView>(R.id.text_substance).text = b.substanceName

        dateButton = findViewById(R.id.btn_date)
        timeButton = findViewById(R.id.btn_time)
        amountField = findViewById(R.id.edit_amount)
        statusLine = findViewById(R.id.text_status)
        saveButton = findViewById(R.id.btn_save)

        shownDose = b.defaultDose.orEmpty()
        amountField.setText(shownDose)
        amountField.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                doseEdited = s?.toString() != shownDose
            }
        })

        dateButton.setOnClickListener { pickDate() }
        timeButton.setOnClickListener { pickTime() }
        findViewById<Button>(R.id.btn_cancel).setOnClickListener { finish() }
        saveButton.setOnClickListener { save() }

        renderMoment()
        refreshDefaultDose(b)
    }

    private fun renderMoment() {
        val date = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(moment.timeInMillis))
        val time = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(moment.timeInMillis))
        dateButton.text = date
        timeButton.text = time
    }

    private fun pickDate() {
        DatePickerDialog(
            this,
            { _, year, month, day ->
                moment.set(Calendar.YEAR, year)
                moment.set(Calendar.MONTH, month)
                moment.set(Calendar.DAY_OF_MONTH, day)
                renderMoment()
            },
            moment.get(Calendar.YEAR),
            moment.get(Calendar.MONTH),
            moment.get(Calendar.DAY_OF_MONTH),
        ).show()
    }

    private fun pickTime() {
        TimePickerDialog(
            this,
            { _, hour, minute ->
                moment.set(Calendar.HOUR_OF_DAY, hour)
                moment.set(Calendar.MINUTE, minute)
                renderMoment()
            },
            moment.get(Calendar.HOUR_OF_DAY),
            moment.get(Calendar.MINUTE),
            AndroidDateFormat.is24HourFormat(this),
        ).show()
    }

    /** Fetches the current DEFAULTS.md dose; keeps the stored one when offline. */
    private fun refreshDefaultDose(b: SampleWidgetPrefs.Binding) {
        val apiBase = SampleWidgetPrefs.apiBase(this) ?: return
        scope.launch {
            val fresh = withContext(Dispatchers.IO) {
                ApiClient.listSubstances(apiBase, this@IntakeDialogActivity).firstOrNull { it.id == b.substanceId }
            } ?: return@launch
            SampleWidgetPrefs.updateDefaultDose(this@IntakeDialogActivity, widgetId, fresh.defaultDose)
            SampleWidgetProvider.updateAppWidget(this@IntakeDialogActivity, AppWidgetManager.getInstance(this@IntakeDialogActivity), widgetId)
            // Only replace what the user has not started to edit.
            if (!doseEdited) {
                shownDose = fresh.defaultDose.orEmpty()
                amountField.setText(shownDose)
            }
        }
    }

    private fun save() {
        val b = binding ?: return
        if (saving) return
        saving = true
        saveButton.isEnabled = false
        statusLine.text = getString(R.string.widget_dialog_saving)
        statusLine.visibility = View.VISIBLE
        val amount = amountField.text.toString().trim().ifEmpty { null }
        val takenAt = IntakeDraft.takenAt(moment)
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                ApiClient.sendIntake(this@IntakeDialogActivity, b.substanceId, b.substanceName, amount, takenAt)
            }
            if (result.ok) {
                toast(getString(R.string.widget_toast_success, entryLabel(b.substanceName, amount, takenAt)))
                finish()
                return@launch
            }
            saving = false
            saveButton.isEnabled = true
            statusLine.text = when {
                result.status == 401 -> getString(R.string.widget_toast_unauth)
                result.status == 0 && result.message == "no-api-base" -> getString(R.string.widget_toast_no_api_base)
                result.status == 0 -> getString(R.string.widget_toast_offline)
                else -> getString(R.string.widget_toast_unknown, result.message)
            }
            if (result.status == 401 || (result.status == 0 && result.message == "no-api-base")) openApp()
        }
    }

    private fun entryLabel(name: String, amount: String?, takenAt: String): String {
        val dose = amount ?: getString(R.string.widget_toast_default_intake)
        val stamp = takenAt.substring(8, 10) + "." + takenAt.substring(5, 7) + ". " + takenAt.substring(11, 16)
        return "$name $dose · $stamp"
    }

    private fun toast(text: String) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
    }

    private fun openApp() {
        startActivity(
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        )
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }
}
