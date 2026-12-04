package org.home.paper.server.dto

data class SeriesCatalogueBatch(
    val items: List<SeriesCatalogItemView>,
    val next: String?
)
