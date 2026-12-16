package app.hn2.ui.item

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import app.hn2.ui.theme.Hn2Theme

/**
 * One story: header, then Comments and Article tabs. Opened from the widget, the story list,
 * or a news.ycombinator.com/item?id= link.
 */
class ItemActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val itemId = intent.getLongExtra(EXTRA_ITEM_ID, -1).takeIf { it > 0 }
            ?: intent.data?.getQueryParameter("id")?.toLongOrNull()
        if (itemId == null) {
            finish()
            return
        }
        val startOnComments = intent.getBooleanExtra(EXTRA_START_ON_COMMENTS, false)
        enableEdgeToEdge()
        setContent {
            Hn2Theme { ItemScreen(itemId, startOnComments, onBack = ::finish) }
        }
    }

    companion object {
        private const val EXTRA_ITEM_ID = "item_id"
        private const val EXTRA_START_ON_COMMENTS = "start_on_comments"

        fun intent(context: Context, itemId: Long, startOnComments: Boolean = false): Intent =
            Intent(context, ItemActivity::class.java)
                .putExtra(EXTRA_ITEM_ID, itemId)
                .putExtra(EXTRA_START_ON_COMMENTS, startOnComments)

        /**
         * A widget tap. The story's URL as data makes each story's intent distinct: Glance would
         * otherwise key it by row, so after a refresh Android matched the new tap to the old task
         * and just brought back the story opened before. CLEAR_TOP replaces a story screen that's
         * already open instead of stacking the new one on top of it.
         */
        fun widgetIntent(context: Context, itemId: Long): Intent =
            intent(context, itemId)
                .setData(Uri.parse("https://news.ycombinator.com/item?id=$itemId"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }
}
