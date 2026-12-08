package org.home.paper.server.controller

import org.home.paper.server.dto.SeriesAutocompletionView
import org.home.paper.server.dto.SeriesCatalogItemView
import org.home.paper.server.dto.SeriesCatalogueBatch
import org.home.paper.server.dto.SeriesFilter
import org.home.paper.server.dto.SeriesMergeRequest
import org.home.paper.server.dto.SeriesSplitRequest
import org.home.paper.server.dto.SeriesUpdateRequest
import org.home.paper.server.service.IssueService
import org.home.paper.server.service.SeriesService
import org.springframework.web.bind.annotation.*

@RestController
@RequestMapping("/series")
class SeriesPublicController(
    private val seriesService: SeriesService,
    private val issueService: IssueService
) {

    @GetMapping("/autocomplete")
    fun findForAutocompletion(
        @RequestParam("title", required = false) titlePart: String?,
        @RequestParam("limit", required = false) limit: Int = 10,
        @RequestParam("offset", required = false) offset: Int = 0
    ): List<SeriesAutocompletionView> {
        return seriesService.findForAutocompletion(titlePart, limit, offset)
    }

    @GetMapping
    fun find(
        @RequestParam("titlePart", required = false) titlePart: String?,
        @RequestParam("limit", required = false) limit: Int = 20,
        @RequestParam("offset", required = false) offset: Int = 0
    ): List<SeriesCatalogItemView> {
        val filter = SeriesFilter(
            namePart = titlePart
        )

        return seriesService.findByFilter(filter, limit, offset)
    }

    @GetMapping("/catalogue")
    fun find(
        @RequestParam("cursor", required = false) cursor: String? = null,
        @RequestParam("limit", required = false) limit: Int = 20,
    ): SeriesCatalogueBatch {
        return seriesService.findByFilter(cursor, limit)
    }

    @GetMapping("/new")
    fun getNew(
        @RequestParam("cursor", required = false) cursor: String? = null,
        @RequestParam("limit", required = false) limit: Int = 20,
    ): SeriesCatalogueBatch {
        return seriesService.getNew(cursor, limit)
    }

    @GetMapping("/subscribed")
    fun getSubscribed(
        @RequestParam("cursor", required = false) cursor: String? = null,
        @RequestParam("limit", required = false) limit: Int = 20,
        @RequestParam("unreadOnly", required = false) unreadOnly: Boolean = false
    ): SeriesCatalogueBatch {
        return seriesService.getSubscribed(cursor, limit, unreadOnly)
    }

    @GetMapping("/{id}")
    fun get(@PathVariable id: Long): SeriesCatalogItemView {
        return seriesService.get(id)
    }

    @GetMapping("/{id}/issues")
    fun getIssues(@PathVariable id: Long) = issueService.getBySeriesId(id)

    @PutMapping("/{id}/subscribe")
    fun subscribe(@PathVariable id: Long) {
        seriesService.subscribe(id)
    }

    @PutMapping("/{id}/unsubscribe")
    fun unsubscribe(@PathVariable id: Long) {
        seriesService.unsubscribe(id)
    }

    @PutMapping("/merge")
    fun merge(@RequestBody body: SeriesMergeRequest) {
        seriesService.merge(body.ids)
    }

    @PutMapping("/split")
    fun split(@RequestBody body: SeriesSplitRequest) {
        seriesService.split(body.oldSeriesId, body.issuesIds)
    }

    @PutMapping("/{id}")
    fun update(@PathVariable("id") id: Long, @RequestBody update: SeriesUpdateRequest) {
        seriesService.update(id, update)
    }
}