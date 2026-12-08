package org.home.paper.server.repository

import org.home.paper.server.dto.SeriesFilter
import org.home.paper.server.model.projection.FilteredSeriesCatalogItemProjection
import org.home.paper.server.repository.model.OffsetKey

interface SeriesFilteringRepository {

    fun findByFilter(filter: SeriesFilter, limit: Int, pageNumber: Int): List<FilteredSeriesCatalogItemProjection>

    fun findByFilter(limit: Int, offsetKey: OffsetKey?): List<FilteredSeriesCatalogItemProjection>

    fun getNew(limit: Int, offsetKey: OffsetKey?): List<FilteredSeriesCatalogItemProjection>

    fun getSubscribed(limit: Int, offsetKey: OffsetKey?, unreadOnly: Boolean): List<FilteredSeriesCatalogItemProjection>
}