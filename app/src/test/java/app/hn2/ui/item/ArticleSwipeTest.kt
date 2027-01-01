package app.hn2.ui.item

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArticleSwipeTest {

    @Test
    fun aFlickSwitchesTabsAndASlowDragScrollsThePage() {
        assertTrue(isTabSwipe(distanceDp = 56f, millis = 60))
        assertFalse(isTabSwipe(distanceDp = 56f, millis = 300))
    }
}
