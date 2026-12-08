package org.home.paper.server.controller

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import jakarta.persistence.EntityManager
import org.assertj.core.api.Assertions.assertThat
import org.home.paper.server.Application
import org.home.paper.server.Dummies.unsavedIssue
import org.home.paper.server.Dummies.unsavedSeries
import org.home.paper.server.dto.SeriesCatalogItemView
import org.home.paper.server.dto.SeriesCatalogueBatch
import org.home.paper.server.dto.SeriesMergeRequest
import org.home.paper.server.dto.SeriesSplitRequest
import org.home.paper.server.model.Issue
import org.home.paper.server.model.ReadingProgress
import org.home.paper.server.model.Series
import org.home.paper.server.model.SeriesSubscription
import org.home.paper.server.repository.IssueRepository
import org.home.paper.server.repository.ReadingProgressRepository
import org.home.paper.server.repository.SeriesRepository
import org.home.paper.server.repository.SeriesSubscriptionRepository
import org.home.paper.server.repository.UserRepository
import org.home.paper.server.repository.model.OffsetKey
import org.home.paper.server.service.JwtService
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.web.servlet.client.RestTestClient
import org.springframework.test.web.servlet.client.expectBody
import org.springframework.transaction.support.TransactionTemplate
import java.util.*
import kotlin.io.encoding.Base64

@SpringBootTest(
    classes = [Application::class],
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT
)
@AutoConfigureRestTestClient
class SeriesPublicControllerTest @Autowired constructor(
    userRepository: UserRepository,
    jwtService: JwtService,
    private val restClient: RestTestClient,
    private val seriesRepository: SeriesRepository,
    private val issueRepository: IssueRepository,
    private val subscriptionRepository: SeriesSubscriptionRepository,
    private val entityManager: EntityManager,
    private val transactionTemplate: TransactionTemplate,
    private val readingProgressRepository: ReadingProgressRepository
) : AbstractControllerTest(userRepository, jwtService) {

    private val mapper = jacksonObjectMapper()

    @AfterEach
    fun afterEach() {
        val tables = listOf("user_data", "series", "issue", "series_subscription")
            .joinToString(", ")

        transactionTemplate.executeWithoutResult {
            entityManager.createNativeQuery("truncate table $tables").executeUpdate()
            entityManager.clear()
        }
    }

    @Test
    fun `series subscribe`() {
        createUser()

        val series = seriesRepository.save(unsavedSeries)

        restClient.put()
            .uri("/series/${series.id}/subscribe")
            .headers { headers -> headers.addAll(authHeaders()) }
            .exchangeSuccessfully()

        val subscriptions = subscriptionRepository.getByUserId(getUser().id)
        assertThat(subscriptions)
            .hasSize(1)
            .first()
            .isEqualTo(SeriesSubscription(getUser().id, series.id!!))
    }

    @Test
    fun `unsubscribe series`() {
        createUser()

        val series = seriesRepository.save(unsavedSeries)

        subscriptionRepository.save(SeriesSubscription(getUser().id, series.id!!))

        var subscriptions = subscriptionRepository.getByUserId(getUser().id)
        assertThat(subscriptions).hasSize(1)

        restClient.put()
            .uri("/series/${series.id}/unsubscribe")
            .headers { headers -> headers.addAll(authHeaders()) }
            .exchangeSuccessfully()

        subscriptions = subscriptionRepository.getByUserId(getUser().id)
        assertThat(subscriptions).hasSize(0)
    }

    @Test
    fun `find unsubscribed series`() {
        createUser()

        val series = seriesRepository.save(Series(null, "test", "someone"))

        val response = restClient.get()
            .uri("/series")
            .headers { headers -> headers.addAll(authHeaders()) }
            .exchangeSuccessfully()

        response.expectBody<List<SeriesCatalogItemView>>()
            .value { values ->
                assertThat(values).isNotEmpty

                val seriesDescription = values?.first()
                assertThat(seriesDescription?.id).isEqualTo(series.id)
                assertThat(seriesDescription?.title).isEqualTo(series.title)
                assertThat(seriesDescription?.subscribed).isEqualTo(false)
            }
    }

    @Test
    fun `find subscribed series`() {
        createUser()

        val series = seriesRepository.save(Series(null, "test", "someone"))
        subscriptionRepository.save(SeriesSubscription(getUser().id, series.id!!))

        seriesRepository.save(unsavedSeries.copy(title = "another title"))

        val response = restClient.get()
            .uri("/series/subscribed")
            .headers { headers -> headers.addAll(authHeaders()) }
            .exchangeSuccessfully()

        response.expectBody<SeriesCatalogueBatch>()
            .value { value ->
                assertThat(value).isNotNull

                assertThat(value?.next).isNull()

                assertThat(value?.items).hasSize(1)

                val actualSeries = value?.items?.first()
                assertThat(actualSeries?.id).isEqualTo(series.id)
                assertThat(actualSeries?.title).isEqualTo(series.title)
                assertThat(actualSeries?.subscribed).isEqualTo(true)
            }
    }

    @Test
    fun `find subscribed unread series`() {
        createUser()

        val series = seriesRepository.save(Series(null, "test", "someone"))
        subscriptionRepository.save(SeriesSubscription(getUser().id, series.id!!))

        issueRepository.save(unsavedIssue(series.id!!))

        val subscribedEmptySeries = seriesRepository.save(unsavedSeries.copy(title = "subscribed, but empty"))
        subscriptionRepository.save(SeriesSubscription(getUser().id, subscribedEmptySeries.id!!))

        seriesRepository.save(unsavedSeries.copy(title = "another title"))

        restClient.get()
            .uri("/series/subscribed?unreadOnly=true")
            .headers { headers -> headers.addAll(authHeaders()) }
            .exchangeSuccessfully()
            .expectBody<SeriesCatalogueBatch>()
            .value { value ->
                assertThat(value).isNotNull

                assertThat(value?.next).isNull()

                assertThat(value?.items).hasSize(1)

                val actualSeries = value?.items?.first()
                assertThat(actualSeries?.id).isEqualTo(series.id)

                val year = Calendar.getInstance().get(Calendar.YEAR)
                assertThat(actualSeries?.title).isEqualTo("${series.title} ($year)")
                assertThat(actualSeries?.subscribed).isEqualTo(true)
            }
    }

    @Test
    fun `find subscribed unread series but everything read`() {
        createUser()

        val series = seriesRepository.save(Series(null, "test", "someone"))
        subscriptionRepository.save(SeriesSubscription(getUser().id, series.id!!))

        val issue = issueRepository.save(unsavedIssue(series.id!!))
        readingProgressRepository.save(ReadingProgress(getUser().id, issue.id!!, issue.pagesCount - 1, System.currentTimeMillis()))

        restClient.get()
            .uri("/series/subscribed?unreadOnly=true")
            .headers { headers -> headers.addAll(authHeaders()) }
            .exchangeSuccessfully()
            .expectBody<SeriesCatalogueBatch>()
            .value { value ->
                assertThat(value?.items).isEmpty()
            }
    }

    @Test
    fun `find by title part`() {
        createUser()

        val series = seriesRepository.save(Series(null, "Amazing Spider-Man", "someone"))
        subscriptionRepository.save(SeriesSubscription(getUser().id, series.id!!))

        val response = restClient.get()
            .uri("/series?titlePart=Spider")
            .headers { headers -> headers.addAll(authHeaders()) }
            .exchangeSuccessfully()

        response.expectBody<List<SeriesCatalogItemView>>()
            .value { values ->
                assertThat(values).isNotEmpty

                val seriesDescription = values?.first()
                assertThat(seriesDescription?.id).isEqualTo(series.id)
                assertThat(seriesDescription?.title).isEqualTo(series.title)
                assertThat(seriesDescription?.subscribed).isEqualTo(true)
            }

        val emptyResponse = restClient.get()
            .uri("/series?titlePart=Batman")
            .headers { headers -> headers.addAll(authHeaders()) }
            .exchangeSuccessfully()

        emptyResponse.expectBody<List<SeriesCatalogItemView>>()
            .value { values -> assertThat(values).isEmpty() }
    }

    @Test
    fun `catalogue pagination`() {
        createUser()

        listOf("Amazing Spider-Man", "Batman", "Bloodshot", "Absolute Superman")
            .map { title ->
                val series = seriesRepository.save(unsavedSeries.copy(title = title))
                issueRepository.save(unsavedIssue(seriesId = series.id!!).copy(number = "1"))
                series
            }
            .sortedBy { it.title }

        restClient.get()
            .uri("/series/catalogue?limit=1")
            .headers { headers -> headers.setBearerAuth(generateToken()) }
            .exchangeSuccessfully()
            .expectBody<SeriesCatalogueBatch>()
            .value { value ->
                assertThat(value).isNotNull

                assertThat(value?.items?.size).isEqualTo(1)
                val item = value!!.items.first()
                val year = Calendar.getInstance().get(Calendar.YEAR)
                assertThat(item.title).isEqualTo("Absolute Superman ($year)")
                checkNextKey(value.next, item.id, "Absolute Superman")
            }
    }

    @Test
    fun `catalogue pagination second page`() {
        createUser()

        val savedSeries = listOf("Amazing Spider-Man", "Batman", "Bloodshot", "Absolute Superman")
            .map { title ->
                val series = seriesRepository.save(unsavedSeries.copy(title = title))
                issueRepository.save(unsavedIssue(seriesId = series.id!!).copy(number = "1"))
                series
            }
            .sortedBy { it.title }

        val json = mapper.writeValueAsString(OffsetKey(savedSeries[0].id!!, savedSeries[0].title))
        val nextKey = Base64.UrlSafe.encode(json.toByteArray())

        restClient.get()
            .uri("/series/catalogue?limit=1&cursor=$nextKey")
            .headers { headers -> headers.setBearerAuth(generateToken()) }
            .exchangeSuccessfully()
            .expectBody<SeriesCatalogueBatch>()
            .value { value ->
                assertThat(value).isNotNull

                assertThat(value?.items?.size).isEqualTo(1)
                val item = value!!.items.first()
                val year = Calendar.getInstance().get(Calendar.YEAR)
                assertThat(item.title).isEqualTo("Amazing Spider-Man ($year)")
                checkNextKey(value.next, item.id, "Amazing Spider-Man")
            }
    }

    @Test
    fun `catalogue pagination last page`() {
        createUser()

        val savedSeries = listOf("Amazing Spider-Man", "Batman", "Bloodshot", "Absolute Superman")
            .map { title ->
                val series = seriesRepository.save(unsavedSeries.copy(title = title))
                issueRepository.save(unsavedIssue(seriesId = series.id!!).copy(number = "1"))
                series
            }
            .sortedBy { it.title }

        val json = mapper.writeValueAsString(OffsetKey(savedSeries[2].id!!, savedSeries[2].title))
        val nextKey = Base64.UrlSafe.encode(json.toByteArray())

        restClient.get()
            .uri("/series/catalogue?limit=2&cursor=$nextKey")
            .headers { headers -> headers.setBearerAuth(generateToken()) }
            .exchangeSuccessfully()
            .expectBody<SeriesCatalogueBatch>()
            .value { value ->
                assertThat(value).isNotNull

                assertThat(value?.items?.size).isEqualTo(1)
                val item = value!!.items.first()
                val year = Calendar.getInstance().get(Calendar.YEAR)
                assertThat(item.title).isEqualTo("Bloodshot ($year)")
                assertThat(value.next).isNull()
            }
    }

    @Test
    fun `catalog pagination with same named series`() {
        createUser()

        val savedSeries = listOf("Batman", "Batman")
            .map { title ->
                val series = seriesRepository.save(unsavedSeries.copy(title = title))
                val issue = unsavedIssue(seriesId = series.id!!).copy(number = "1")

                issueRepository.save(issue)
                series
            }

        val json = mapper.writeValueAsString(OffsetKey(savedSeries[0].id!!, savedSeries[0].title))
        val nextKey = Base64.UrlSafe.encode(json.toByteArray())

        restClient.get()
            .uri("/series/catalogue?limit=1&cursor=$nextKey")
            .headers { headers -> headers.setBearerAuth(generateToken()) }
            .exchangeSuccessfully()
            .expectBody<SeriesCatalogueBatch>()
            .value { value ->
                assertThat(value).isNotNull

                assertThat(value?.items?.size).isEqualTo(1)
                val item = value!!.items.first()

                val year = Calendar.getInstance().get(Calendar.YEAR)
                assertThat(item.title).isEqualTo("Batman ($year)")
                checkNextKey(value.next, savedSeries[1].id!!, "Batman")
            }
    }

    @Test
    fun `catalogue pagination with bad next key`() {
        createUser()

        restClient.get()
            .uri("/series/catalogue?limit=1&cursor=garbage")
            .headers { headers -> headers.setBearerAuth(generateToken()) }
            .exchange()
            .expectStatus().isBadRequest
    }

    @Test
    fun `new comics releases`() {
        createUser()

        listOf("Amazing Spider-Man", "Batman", "Bloodshot", "Absolute Superman")
            .forEachIndexed { index, title ->
                val publicationDateMillis = System.currentTimeMillis() - index * 8 * 24 * 60 * 60 * 1000

                val series = seriesRepository.save(unsavedSeries.copy(title = title))
                val unsavedIssue = unsavedIssue(seriesId = series.id!!)
                    .copy(
                        number = "1",
                        publicationDate = Date(publicationDateMillis)
                    )
                issueRepository.save(unsavedIssue)

                if (index == 0) {
                    issueRepository.save(
                        unsavedIssue(seriesId = series.id!!)
                            .copy(
                                number = "2",
                                publicationDate = Date(publicationDateMillis)
                            )
                    )
                }
            }

        restClient.get()
            .uri("/series/new")
            .headers { headers -> headers.setBearerAuth(generateToken()) }
            .exchangeSuccessfully()
            .expectBody<SeriesCatalogueBatch>()
            .value { value ->
                assertThat(value).isNotNull

                assertThat(value?.items?.size).isEqualTo(1)
                val item = value!!.items.first()
                val year = Calendar.getInstance().get(Calendar.YEAR)
                assertThat(item.title).isEqualTo("Amazing Spider-Man ($year)")
                assertThat(item.issuesCount).isEqualTo(2)
                assertThat(value.next).isNull()
            }

    }

    private fun checkNextKey(key: String?, id: Long, title: String) {
        val json = mapper.writeValueAsString(OffsetKey(id, title))
        assertThat(key).isEqualTo(Base64.UrlSafe.encode(json.toByteArray()))
    }

    @Test
    fun `merge series`() {
        createUser()

        val series1 = seriesRepository.save(Series(null, "test", "someone"))
        val series2 = seriesRepository.save(Series(null, "test", "someone"))

        val issue1 = issueRepository.save(
            Issue(
                number = "3",
                seriesId = series1.id!!,
                pagesCount = 10,
                publicationDate = Date()
            )
        )

        val issue2 = issueRepository.save(
            issue1.copy(
                id = null,
                number = "4",
                seriesId = series2.id!!
            )
        )

        val request = SeriesMergeRequest(listOf(series1.id!!, series2.id!!))

        val headers = authHeaders()

        restClient.put()
            .uri("/series/merge")
            .body(request)
            .headers { h -> h.addAll(headers) }
            .exchangeSuccessfully()

        val actual = restClient.get()
            .uri("/series")
            .headers { h -> h.addAll(headers) }
            .exchangeSuccessfully()

        val expectedView = SeriesCatalogItemView(
            id = series1.id!!,
            title = "${series1.title} (${Calendar.getInstance().get(Calendar.YEAR)})",
            issuesCount = 2,
            publisher = series1.publisher,
            cover = "/pages/${issue2.id}/0",
            ended = false
        )

        actual.expectBody<List<SeriesCatalogItemView>>()
            .value { values ->
                assertThat(values?.size).isEqualTo(1)
                assertThat(values).isEqualTo(listOf(expectedView))
            }
    }

    @Test
    fun `split series`() {
        createAdmin()

        val series = seriesRepository.save(Series(null, "test", "someone"))
        val seriesId = series.id!!
        val issue1 = issueRepository.save(
            Issue(
                number = "3",
                seriesId = seriesId,
                pagesCount = 10,
                publicationDate = Date()
            )
        )

        val issue2 = issueRepository.save(
            issue1.copy(
                id = null,
                number = "4",
                seriesId = seriesId
            )
        )

        val request = SeriesSplitRequest(
            oldSeriesId = seriesId,
            issuesIds = listOf(issue2.id!!)
        )

        val headers = authHeaders()

        restClient.put()
            .uri("/series/split")
            .body(request)
            .headers { h -> h.addAll(headers) }
            .exchangeSuccessfully()

        val actual = restClient.get()
            .uri("/series")
            .headers { h -> h.addAll(headers) }
            .exchangeSuccessfully()

        actual.expectBody<List<SeriesCatalogItemView>>()
            .value { values ->
                assertThat(values?.size).isEqualTo(2)

                assertThat(values).matches {
                    for (view in it) {
                        assertThat(view.title)
                            .isEqualTo("${series.title} (${Calendar.getInstance().get(Calendar.YEAR)})")
                        assertThat(view.publisher).isEqualTo(series.publisher)
                        assertThat(view.issuesCount).isEqualTo(1)
                        assertThat(view.ended).isEqualTo(false)
                        assertThat(view.cover).containsAnyOf("/pages/${issue1.id}/0", "/pages/${issue2.id}/0")
                    }

                    return@matches true
                }
            }
    }

}