package app.hn2.ui.item

import android.content.Context
import android.content.Intent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import app.hn2.data.Story
import app.hn2.util.hnItemUrl
import app.hn2.util.samePage

/** One link the Share menu offers. Only the URL is shared, so it pastes cleanly anywhere. */
internal class ShareOption(val label: String, val url: String)

/**
 * The story's article and its HN discussion, plus the page the article view is on once it has
 * moved somewhere else. Opening a link in a browser goes through the share sheet too.
 */
internal fun shareOptions(story: Story, pageUrl: String?): List<ShareOption> = buildList {
    val articleUrl = story.url
    if (pageUrl != null && articleUrl != null && !samePage(pageUrl, articleUrl)) {
        add(ShareOption("This page", pageUrl))
    }
    if (articleUrl != null) add(ShareOption("Original article", articleUrl))
    add(ShareOption("HN discussion", hnItemUrl(story.id)))
}

/** Shares straight away when there's only one link (text posts), and otherwise asks which. */
@Composable
internal fun ShareButton(options: List<ShareOption>) {
    val context = LocalContext.current
    var showMenu by remember { mutableStateOf(false) }
    IconButton(onClick = { if (options.size == 1) share(context, options.single()) else showMenu = true }) {
        Icon(Icons.Rounded.Share, "Share")
        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.label) },
                    onClick = {
                        showMenu = false
                        share(context, option)
                    },
                )
            }
        }
    }
}

private fun share(context: Context, option: ShareOption) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, option.url)
    context.startActivity(Intent.createChooser(send, null))
}
