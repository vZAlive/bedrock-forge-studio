package forge.studio

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ForgeViewModel(app: Application) : AndroidViewModel(app) {
    val repo = Repository(app)
    var busy by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
    var celebrate by mutableStateOf(false)
    var editing by mutableStateOf<Asset?>(null)

    /** Runs file and database work off the main thread and reports every failure. */
    fun <T> run(work: suspend Repository.() -> T, done: (T) -> Unit = {}) {
        if (busy) {
            message = "Still working on the last task. Try again in a moment."
            return
        }
        busy = true
        viewModelScope.launch {
            try {
                done(withContext(Dispatchers.IO) { repo.work() })
            } catch (e: CancellationException) {
                throw e
            } catch (e: OutOfMemoryError) {
                message = "Not enough memory for that file"
            } catch (e: Exception) {
                message = e.message ?: e.javaClass.simpleName
            } finally {
                busy = false
            }
        }
    }
}
