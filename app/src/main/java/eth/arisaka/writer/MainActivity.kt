package eth.arisaka.writer

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import eth.arisaka.writer.ui.WriterScreen
import eth.arisaka.writer.ui.WriterTheme

class MainActivity : ComponentActivity() {
    private val model: WriterViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            WriterTheme {
                WriterScreen(state = model.state, onAction = model::dispatch)
            }
        }
    }

    override fun onStop() {
        model.flushLocalDraft()
        super.onStop()
    }
}
