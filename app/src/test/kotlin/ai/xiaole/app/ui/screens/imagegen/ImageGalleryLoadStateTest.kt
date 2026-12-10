package ai.xiaole.app.ui.screens.imagegen

import org.junit.Assert.assertEquals
import org.junit.Test

class ImageGalleryLoadStateTest {
    @Test
    fun presentationDistinguishesLoadingErrorEmptyAndContent() {
        assertEquals(ImageGalleryPresentation.LOADING, imageGalleryPresentation(isLoading = true, failure = null, count = 0))
        assertEquals(ImageGalleryPresentation.ERROR, imageGalleryPresentation(isLoading = false, failure = "disk", count = 0))
        assertEquals(ImageGalleryPresentation.EMPTY, imageGalleryPresentation(isLoading = false, failure = null, count = 0))
        assertEquals(ImageGalleryPresentation.CONTENT, imageGalleryPresentation(isLoading = false, failure = null, count = 2))
    }
}
