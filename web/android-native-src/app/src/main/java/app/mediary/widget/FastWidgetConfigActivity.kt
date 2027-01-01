package app.mediary.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import app.mediary.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Konfigurations-Activity der Fast-Widgets: Substanz wählen und die Dosis
 * festlegen, die jeder Klick protokolliert. Die Dosis ist mit dem Wert aus
 * DEFAULTS.md vorbelegt und frei editierbar; ein leeres Feld heißt "der
 * Server nimmt die Standarddosis".
 */
class FastWidgetConfigActivity : AppCompatActivity() {

    private var widgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var substances: List<IntakeDraft.Substance> = emptyList()
    private lateinit var spinner: Spinner
    private lateinit var doseField: EditText
    private lateinit var statusLine: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_fast_widget_config)
        title = getString(R.string.widget_fast_config_title)

        // Bei Back entfernt das System die unkonfigurierte Instanz wieder.
        setResult(RESULT_CANCELED)

        widgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        )
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        spinner = findViewById(R.id.spinner_substance)
        doseField = findViewById(R.id.edit_dose)
        statusLine = findViewById(R.id.text_status)

        findViewById<Button>(R.id.btn_save).setOnClickListener { onSave() }

        loadSubstances()
    }

    private fun loadSubstances() {
        val apiBase = SampleWidgetPrefs.apiBase(this)
        if (apiBase.isNullOrBlank()) {
            statusLine.text = getString(R.string.widget_config_no_api_base)
            statusLine.visibility = View.VISIBLE
            findViewById<Button>(R.id.btn_save).isEnabled = false
            return
        }
        statusLine.text = getString(R.string.widget_config_loading)
        statusLine.visibility = View.VISIBLE
        scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                ApiClient.listSubstances(apiBase, this@FastWidgetConfigActivity)
            }
            substances = loaded
            statusLine.visibility = View.GONE
            if (loaded.isEmpty()) {
                statusLine.text = getString(R.string.widget_config_load_failed)
                statusLine.visibility = View.VISIBLE
                findViewById<Button>(R.id.btn_save).isEnabled = false
                return@launch
            }
            spinner.adapter = ArrayAdapter(
                this@FastWidgetConfigActivity,
                android.R.layout.simple_spinner_dropdown_item,
                loaded.map { it.name },
            )
            // Vorhandene Bindung (Long-Press → Konfigurieren) wiederherstellen,
            // sonst die erste Substanz mit ihrer Dosis aus DEFAULTS.md.
            val existing = FastWidgetPrefs.read(this@FastWidgetConfigActivity, widgetId)
            val pickIdx = existing?.let { ex ->
                loaded.indexOfFirst { it.id == ex.substanceId }.takeIf { it >= 0 }
            } ?: 0
            spinner.setSelection(pickIdx)
            doseField.setText(existing?.dose ?: loaded[pickIdx].defaultDose.orEmpty())
            spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    // Die Dosis folgt der Substanz: ihr Wert aus DEFAULTS.md.
                    doseField.setText(loaded.getOrNull(position)?.defaultDose.orEmpty())
                }

                override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            }
        }
    }

    private fun onSave() {
        val selected = substances.getOrNull(spinner.selectedItemPosition)
        if (selected == null) {
            Toast.makeText(this, R.string.widget_config_pick_substance, Toast.LENGTH_SHORT).show()
            return
        }
        FastWidgetPrefs.write(
            this,
            widgetId,
            FastWidgetPrefs.Binding(
                substanceId = selected.id,
                substanceName = selected.name,
                dose = doseField.text.toString().trim().ifEmpty { null },
                colorHex = selected.colorHex,
                lastTakenAt = null,
            ),
        )
        val mgr = AppWidgetManager.getInstance(this)
        FastWidgetProvider.updateAppWidget(this, mgr, widgetId)
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        finish()
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }
}
