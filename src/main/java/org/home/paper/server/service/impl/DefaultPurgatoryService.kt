package org.home.paper.server.service.impl

import jakarta.transaction.Transactional
import org.home.paper.server.dto.ApproveRequest
import org.home.paper.server.dto.JobView
import org.home.paper.server.exceptions.IllegalStateException
import org.home.paper.server.exceptions.ObjectNotFoundException
import org.home.paper.server.extensions.entity
import org.home.paper.server.model.*
import org.home.paper.server.repository.IssueRepository
import org.home.paper.server.repository.JobRepository
import org.home.paper.server.repository.PurgatoryRepository
import org.home.paper.server.repository.SeriesRepository
import org.home.paper.server.service.PurgatoryService
import org.home.paper.server.service.SSEStreamComponent
import org.home.paper.server.service.SSEStreamComponent.Channel
import org.home.paper.server.service.StorageService
import org.home.paper.server.service.toView
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.stereotype.Service
import org.springframework.web.multipart.MultipartFile
import java.util.*
import kotlin.jvm.optionals.getOrElse

@Service
class DefaultPurgatoryService(
    private val purgatoryRepository: PurgatoryRepository,
    private val issueRepository: IssueRepository,
    private val seriesRepository: SeriesRepository,
    private val storageService: StorageService,
    private val jobRepository: JobRepository,
    streamer: SSEStreamComponent
) : AbstractBroadcastingService<PurgatoryItem>(
    streamer,
    Channel.PURGATORY,
), PurgatoryService {

    override fun insert(meta: ArchiveMeta): PurgatoryItem {
        val item = PurgatoryItem(meta = meta)
        return purgatoryRepository.insert(item)
    }

    override fun getAll(): List<PurgatoryItem> {
        return purgatoryRepository.getAll()
    }

    @Transactional
    override fun delete(id: Long) {
        purgatoryRepository.delete(id)
        storageService.deletePurgatoryDir(id)
    }

    @Transactional
    override fun approve(request: ApproveRequest) {
        val (purgatoryId, seriesUpdate, issueUpdate) = request
        val series = if (seriesUpdate.id == null) {
            seriesRepository.save(
                Series(
                    title = seriesUpdate.title,
                    publisher = seriesUpdate.publisher
                )
            )
        } else {
            seriesRepository.findById(seriesUpdate.id)
                .getOrElse {
                    throw ObjectNotFoundException("Series", seriesUpdate.id)
                }
        }

        val issue = Issue(
            number = issueUpdate.number,
            summary = issueUpdate.summary ?: "",
            seriesId = series.id!!,
            pagesCount = issueUpdate.pagesCount,
            publicationDate = issueUpdate.publicationDate
        )

        val savedIssue = issueRepository.save(issue)

        storageService.transfer(purgatoryId, savedIssue.id!!)

        purgatoryRepository.delete(purgatoryId)
        storageService.deletePurgatoryDir(purgatoryId)
    }

    override fun deletePage(id: Long, number: Int) {
        val issue = purgatoryRepository.get(id) ?: throw ObjectNotFoundException("Issue", id)
        storageService.purgatory.deleteFile(id, number)

        val pagesCount = issue.meta.pagesCount - 1
        val issueUpdate = issue.copy(
            meta = issue.meta.copy(pagesCount = pagesCount)
        )

        purgatoryRepository.update(issueUpdate)
    }

    override fun uploadFile(file: MultipartFile): JobView {
        val uuid = UUID.randomUUID().toString()
        val fileName = file.originalFilename ?: throw IllegalStateException("File name not sent")

        val storedFile = storageService.storePurgatoryArchive(file.inputStream, uuid)
        val job = Job(
            fileName = fileName,
            filePath = storedFile.path,
            uploadedBy = SecurityContextHolder.getContext().entity().username
        )

        val savedJob = jobRepository.save(job)
        return savedJob.toView()
    }
}