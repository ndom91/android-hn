package app.hn2.widget

import android.content.Context
import android.graphics.Paint
import android.text.format.DateFormat
import android.util.TypedValue
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.Spacer
import androidx.glance.layout.width
import androidx.glance.layout.height
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import app.hn2.R
import app.hn2.data.Section
import app.hn2.ui.item.ItemActivity
import app.hn2.ui.list.MainActivity
import java.util.Date

val ItemIdKey = ActionParameters.Key<Long>(ItemActivity.EXTRA_ITEM_ID)

/** Home-screen list of stories for one section. Tapping a story opens its article. */
class StoriesWidget : GlanceAppWidget() {

    override val stateDefinition = PreferencesGlanceStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent { WidgetContent(currentState()) }
    }
}

@Composable
private fun WidgetContent(prefs: Preferences) {
    val context = LocalContext.current
    val section = Section.fromName(prefs[WidgetKeys.section])
    val theme = WidgetTheme.fromName(prefs[WidgetKeys.theme])
    val sizes = WidgetTextSize.fromName(prefs[WidgetKeys.textSize])
    val spacing = WidgetSpacing.fromName(prefs[WidgetKeys.spacing])
    val stories = decodeWidgetStories(prefs[WidgetKeys.stories])
    val loading = prefs[WidgetKeys.loading] == true
    val error = prefs[WidgetKeys.error]
    val updatedAt = prefs[WidgetKeys.updatedAt]
    val mono = MonoText(context)

    Column(
        GlanceModifier
            .fillMaxSize()
            .cornerRadius(24.dp)
            .then(
                if (theme == WidgetTheme.TRANSPARENT) GlanceModifier.background(ImageProvider(R.drawable.widget_glass))
                else GlanceModifier.background(theme.background),
            )
            .padding(horizontal = 16.dp),
    ) {
        // "[Y] / TOP": which list this widget shows. Tapping it opens that list in the app.
        Row(
            GlanceModifier.fillMaxWidth().padding(top = spacing.header.dp + 6.dp, bottom = spacing.header.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val header = mono.draw(
                listOf(MonoRun(" / ", theme.secondary), MonoRun(section.name, theme.text)),
                sizes.header - 2,
            )
            Row(
                GlanceModifier
                    .defaultWeight()
                    .clickable(actionStartActivity(MainActivity.intent(context, section))),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(
                    provider = ImageProvider(R.drawable.ic_hn_badge),
                    contentDescription = "Hacker News",
                    modifier = GlanceModifier.size(sizes.header.dp + 5.dp),
                )
                Spacer(GlanceModifier.width(4.dp))
                Image(
                    provider = ImageProvider(header.bitmap),
                    contentDescription = section.title,
                    modifier = GlanceModifier.size(header.widthDp.dp, header.heightDp.dp),
                )
            }
            val status = when {
                loading -> "…"
                error != null -> "offline"
                updatedAt != null -> DateFormat.getTimeFormat(context).format(Date(updatedAt))
                else -> ""
            }
            if (status.isNotEmpty()) {
                val time = mono.draw(listOf(MonoRun(status, theme.secondary)), sizes.header - 2)
                Image(
                    provider = ImageProvider(time.bitmap),
                    contentDescription = status,
                    modifier = GlanceModifier.size(time.widthDp.dp, time.heightDp.dp),
                )
            }
            Image(
                provider = ImageProvider(R.drawable.ic_refresh),
                contentDescription = "Refresh",
                colorFilter = ColorFilter.tint(ColorProvider(theme.text)),
                modifier = GlanceModifier
                    .size(36.dp)
                    .padding(start = 8.dp, top = 8.dp, bottom = 8.dp, end = 0.dp)
                    .clickable(actionRunCallback<RefreshAction>()),
            )
        }

        if (stories.isEmpty()) {
            Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    if (error != null && !loading) "Couldn't load stories. Tap refresh." else "Loading…",
                    style = TextStyle(color = ColorProvider(theme.secondary), fontSize = sizes.title.sp),
                )
            }
        } else {
            LazyColumn {
                items(stories, itemId = { it.id }) { story -> StoryItem(story, theme, sizes, spacing) }
                item { Spacer(GlanceModifier.height(8.dp)) }
            }
        }
    }
}

/** One story: a bold two-line title over a points, comments and site line. */
@Composable
private fun StoryItem(story: WidgetStory, theme: WidgetTheme, sizes: WidgetTextSize, spacing: WidgetSpacing) {
    val context = LocalContext.current
    Column(
        GlanceModifier
            .fillMaxWidth()
            .padding(vertical = spacing.story.dp)
            .clickable(actionStartActivity<ItemActivity>(actionParametersOf(ItemIdKey to story.id))),
    ) {
        AndroidRemoteViews(
            storyText(context, R.layout.widget_story_title, R.id.title, story.title, theme.text, sizes.title, bold = true),
            GlanceModifier.fillMaxWidth(),
        )
        AndroidRemoteViews(storyMeta(context, story, theme, sizes), GlanceModifier.fillMaxWidth().padding(top = 3.dp))
    }
}

/**
 * Fills in a widget TextView [layout]. [bold] thickens the text with a paint flag rather than a
 * font weight, because on some phones the home screen draws widget text in the system font
 * whatever the layout asks for, and that font may have no bold.
 */
private fun storyText(
    context: Context,
    layout: Int,
    viewId: Int,
    text: String,
    color: Color,
    sizeSp: Int,
    bold: Boolean = false,
) = RemoteViews(context.packageName, layout).apply {
    setTextViewText(viewId, text)
    setTextColor(viewId, color.toArgb())
    setTextViewTextSize(viewId, TypedValue.COMPLEX_UNIT_SP, sizeSp.toFloat())
    if (bold) setInt(viewId, "setPaintFlags", BoldPaintFlags)
}

/** Fills in widget_story_meta.xml: points (orange for a hot story), comments and the site. */
private fun storyMeta(context: Context, story: WidgetStory, theme: WidgetTheme, sizes: WidgetTextSize) =
    RemoteViews(context.packageName, R.layout.widget_story_meta).apply {
        val pointsColor = if (story.isHot) HnOrange else theme.secondary
        fun text(viewId: Int, text: String, color: Color) {
            setTextViewText(viewId, text)
            setTextColor(viewId, color.toArgb())
            setTextViewTextSize(viewId, TypedValue.COMPLEX_UNIT_SP, sizes.meta.toFloat())
        }
        text(R.id.points, story.score.toString(), pointsColor)
        text(R.id.comments, story.comments.toString(), theme.secondary)
        text(R.id.domain, story.domain.orEmpty(), theme.secondary)
        setInt(R.id.points_icon, "setColorFilter", pointsColor.toArgb())
        setInt(R.id.comments_icon, "setColorFilter", theme.secondary.toArgb())
        setContentDescription(R.id.points, "${story.score} points")
        setContentDescription(R.id.comments, "${story.comments} comments")
    }

// A TextView's usual paint flags, plus fake bold.
private const val BoldPaintFlags = Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or
    Paint.DEV_KERN_TEXT_FLAG or Paint.FAKE_BOLD_TEXT_FLAG
