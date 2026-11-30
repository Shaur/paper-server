package org.home.paper.server.service

import org.home.paper.server.dto.ApproveRequest
import org.home.paper.server.dto.JobView
import org.home.paper.server.model.ArchiveMeta
import org.home.paper.server.model.PurgatoryItem
import org.springframework.web.multipart.MultipartFile

interface PurgatoryService : BroadcastingService {

    fun insert(meta: ArchiveMeta): PurgatoryItem

    fun getAll(): List<PurgatoryItem>

    fun delete(id: Long)

    fun approve(request: ApproveRequest)

    fun deletePage(id: Long, number: Int)

    fun uploadFile(file: MultipartFile): JobView

}