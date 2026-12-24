package io.github.luy.xiaoleai.data.library

internal object CommunityCenterProjection {
    fun itemsFor(index: CommunityCatalogIndex, kind: CommunityItemKind): List<CommunityItemManifest> =
        index.items.filter { it.itemKind == kind }
}
