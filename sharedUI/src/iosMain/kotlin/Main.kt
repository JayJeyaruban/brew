import androidx.compose.ui.window.ComposeUIViewController
import app.cash.sqldelight.driver.native.NativeSqliteDriver
import com.jayjeyaruban.brew.App
import com.jayjeyaruban.brew.data.database.DatabaseDriverFactory
import com.jayjeyaruban.brew.di.AppGraph
import platform.UIKit.UIViewController

@Suppress("FunctionName")
fun MainViewController(): UIViewController = ComposeUIViewController {
    App(AppGraph(DatabaseDriverFactory { schema, db -> NativeSqliteDriver(schema, db) }))
}
