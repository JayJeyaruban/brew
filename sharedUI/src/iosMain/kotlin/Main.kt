import androidx.compose.ui.window.ComposeUIViewController
import app.cash.sqldelight.driver.native.NativeSqliteDriver
import com.jayjeyaruban.brew.App
import com.jayjeyaruban.brew.data.database.DatabaseDriverFactory
import com.jayjeyaruban.brew.di.AppGraph
import com.jayjeyaruban.brew.ui.runtime.LocalAuthoringAdapter
import platform.UIKit.UIViewController

@Suppress("FunctionName")
fun MainViewController(authoring: LocalAuthoringAdapter): UIViewController = ComposeUIViewController {
    App(AppGraph(DatabaseDriverFactory { schema, db -> NativeSqliteDriver(schema, db) }), authoring)
}
