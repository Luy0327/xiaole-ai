package ai.xiaole.app.ui.screens.imagegen

internal enum class ImageGalleryPresentation { LOADING, ERROR, EMPTY, CONTENT }

internal fun imageGalleryPresentation(
    isLoading: Boolean,
    failure: String?,
    count: Int,
): ImageGalleryPresentation = when {
    isLoading -> ImageGalleryPresentation.LOADING
    failure != null -> ImageGalleryPresentation.ERROR
    count == 0 -> ImageGalleryPresentation.EMPTY
    else -> ImageGalleryPresentation.CONTENT
}
