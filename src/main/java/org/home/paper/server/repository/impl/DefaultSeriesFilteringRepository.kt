package org.home.paper.server.repository.impl

import jakarta.persistence.EntityManager
import org.home.paper.server.dto.SeriesFilter
import org.home.paper.server.extensions.entity
import org.home.paper.server.model.projection.FilteredSeriesCatalogItemProjection
import org.home.paper.server.repository.SeriesFilteringRepository
import org.home.paper.server.repository.model.OffsetKey
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.stereotype.Repository

@Repository
class DefaultSeriesFilteringRepository(
    private val em: EntityManager
) : SeriesFilteringRepository {

    private val query = """
            select 
                s.id as id,
                s.title as title,
                s.publisher as publisher,
                min(EXTRACT(YEAR FROM i.publication_date)) as minYear, 
                max(EXTRACT(YEAR FROM i.publication_date)) as maxYear,
                min(i.id) as minIssueId,
                max(i.id) as maxIssueId,
                count(i.id) as issuesCount,
                exists (select 1 from series_subscription ss where ss.series_id = s.id and ss.user_id = :userId) as subscribed,
                count(case when rp.current_page + 1 = i.pages_count then 1 end) as completedIssuesCount,
                s.is_ended as isEnded
            from series s 
                left join issue i on i.series_id = s.id
                left join reading_progress rp on (rp.issue_id = i.id and rp.user_id = :userId) %s
            group by s.id, s.title
            order by count(case when rp.current_page + 1 = i.pages_count then 1 end) = count(i.id), s.title
        """

    override fun findByFilter(
        filter: SeriesFilter,
        limit: Int,
        pageNumber: Int
    ): List<FilteredSeriesCatalogItemProjection> {
        val userId = SecurityContextHolder.getContext().entity().id

        val filterConditions = listOfNotNull(
            filter.namePart?.let { "s.title like :titlePart" }
        )
            .ifEmpty { null }
            ?.joinToString(" and ", prefix = " where ") ?: ""

        val completedQuery = query.format(filterConditions)

        val typedQuery = em.createNativeQuery(completedQuery, FilteredSeriesCatalogItemProjection::class.java)
            .setParameter("userId", userId)
            .setMaxResults(limit)
            .setFirstResult(pageNumber * limit)

        filter.namePart?.let { typedQuery.setParameter("titlePart", "%$it%") }

        return typedQuery.resultList as List<FilteredSeriesCatalogItemProjection>
    }

    override fun findByFilter(limit: Int, offsetKey: OffsetKey?): List<FilteredSeriesCatalogItemProjection> {
        val userId = SecurityContextHolder.getContext().entity().id

        val filterConditions = listOfNotNull(
            offsetKey?.let { "(s.title, s.id) > (:lastSeriesTitle, :lastSeriesId)" }
        )
            .ifEmpty { null }
            ?.joinToString(" and ", prefix = " where ") ?: ""

        val sql = """
            select
                s.id as id,
                s.title as title,
                s.publisher as publisher,
                min(EXTRACT(YEAR FROM i.publication_date)) as minYear,
                max(EXTRACT(YEAR FROM i.publication_date)) as maxYear,
                min(i.id) as minIssueId,
                max(i.id) as maxIssueId,
                count(i.id) as issuesCount,
                exists (select 1 from series_subscription ss where ss.series_id = s.id and ss.user_id = :userId) as subscribed,
                count(case when rp.current_page + 1 = i.pages_count then 1 end) as completedIssuesCount,
                s.is_ended as isEnded
            from series s
                     left join issue i on i.series_id = s.id
                     left join reading_progress rp on (rp.issue_id = i.id and rp.user_id = :userId)
            %s
            group by s.id, s.title
            order by s.title, s.id
        """.trimIndent()

        val completedQuery = sql.format(filterConditions)

        val typedQuery = em.createNativeQuery(completedQuery, FilteredSeriesCatalogItemProjection::class.java)
            .setParameter("userId", userId)
            .setMaxResults(limit)

        offsetKey?.let {
            typedQuery.setParameter("lastSeriesId", offsetKey.id)
                .setParameter("lastSeriesTitle", offsetKey.title)
        }

        return typedQuery.resultList as List<FilteredSeriesCatalogItemProjection>
    }

    override fun getNew(
        limit: Int,
        offsetKey: OffsetKey?
    ): List<FilteredSeriesCatalogItemProjection> {
        val userId = SecurityContextHolder.getContext().entity().id

        val condition = offsetKey?.let { " and (s.title, s.id) > (:lastSeriesTitle, :lastSeriesId)" } ?: ""

        val sql = """
            select
                s.id as id,
                s.title as title,
                s.publisher as publisher,
                min(EXTRACT(YEAR FROM i.publication_date)) as minYear,
                max(EXTRACT(YEAR FROM i.publication_date)) as maxYear,
                min(i.id) as minIssueId,
                max(i.id) as maxIssueId,
                count(i.id) as issuesCount,
                exists (select 1 from series_subscription ss where ss.series_id = s.id and ss.user_id = :userId) as subscribed,
                count(case when rp.current_page + 1 = i.pages_count then 1 end) as completedIssuesCount,
                s.is_ended as isEnded
            from issue i
                     left join series s on i.series_id = s.id
                     left join reading_progress rp on (rp.issue_id = i.id and rp.user_id = :userId)
            where (publication_date::date >= date_trunc('week', now() - interval '2 days') + interval '2 days')
            %s
            group by s.id, s.title
            order by s.title, s.id
        """.trimIndent()

        val completedQuery = sql.format(condition)
        val typedQuery = em.createNativeQuery(completedQuery, FilteredSeriesCatalogItemProjection::class.java)
            .setParameter("userId", userId)
            .setMaxResults(limit)

        offsetKey?.let {
            typedQuery.setParameter("lastSeriesId", offsetKey.id)
                .setParameter("lastSeriesTitle", offsetKey.title)
        }

        return typedQuery.resultList as List<FilteredSeriesCatalogItemProjection>
    }

    override fun getSubscribed(
        limit: Int,
        offsetKey: OffsetKey?,
        unreadOnly: Boolean
    ): List<FilteredSeriesCatalogItemProjection> {
        val userId = SecurityContextHolder.getContext().entity().id

        val offsetCondition = offsetKey?.let { " and (s.title, s.id) > (:lastSeriesTitle, :lastSeriesId)" } ?: ""
        val havingCondition = if (unreadOnly) " having count(case when rp.current_page + 1 = i.pages_count then 1 end) < count(i.id)" else ""

        val sql = """
            select
                s.id as id,
                s.title as title,
                s.publisher as publisher,
                min(EXTRACT(YEAR FROM i.publication_date)) as minYear,
                max(EXTRACT(YEAR FROM i.publication_date)) as maxYear,
                min(i.id) as minIssueId,
                max(i.id) as maxIssueId,
                count(i.id) as issuesCount,
                true as subscribed,
                count(case when rp.current_page + 1 = i.pages_count then 1 end) as completedIssuesCount,
                s.is_ended as isEnded
            from series_subscription ss
                     join series s on s.id = ss.series_id
                     left join issue i on s.id = i.series_id
                     left join reading_progress rp on (rp.issue_id = i.id and rp.user_id = :userId)
            where (ss.user_id = :userId) %s
            group by s.id, s.title
            %s
            order by s.title, s.id
        """.trimIndent()

        val completedQuery = sql.format(offsetCondition, havingCondition)
        val typedQuery = em.createNativeQuery(completedQuery, FilteredSeriesCatalogItemProjection::class.java)
            .setParameter("userId", userId)
            .setMaxResults(limit)

        offsetKey?.let {
            typedQuery.setParameter("lastSeriesId", offsetKey.id)
                .setParameter("lastSeriesTitle", offsetKey.title)
        }

        return typedQuery.resultList as List<FilteredSeriesCatalogItemProjection>
    }
}