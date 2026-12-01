package org.home.paper.server.service

import org.home.paper.server.dto.DiskStatsView
import org.home.paper.server.dto.PageSize
import org.home.paper.server.exceptions.FileNotFoundException
import org.home.paper.server.exceptions.ResizeTimeoutException
import org.imgscalr.Scalr
import java.io.File
import java.io.InputStream
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.imageio.ImageIO

interface StorageService {

    fun deletePurgatoryDir(id: Long)

    fun transfer(purgatoryId: Long, issueId: Long)

    fun storePurgatoryArchive(source: InputStream, name: String): File

    fun resolvePurgatoryDir(id: Long): File

    fun diskInfo(): DiskStatsView

    val purgatory: Storage

    val page: Storage

    class Storage(
        private val dir: File,
        private val cacheDir: File
    ) {
        companion object {
            private val COMPARATOR = compareBy<File> { it.nameWithoutExtension.length }.then(naturalOrder())
        }

        private val pool = Executors.newFixedThreadPool(5)

        private fun resize(originalImg: File, size: PageSize, cacheDir: File): Callable<File> {
            return Callable<File> {
                val scaledFile = cacheDir.listFiles()
                    ?.firstOrNull { it.name == originalImg.name }

                if (scaledFile != null) {
                    return@Callable scaledFile
                }

                //If a format unsupported, return the full image. Not the best solution, but better than nothing
                val inputImage = ImageIO.read(originalImg) ?: return@Callable originalImg

                val resizedImage = Scalr.resize(
                    inputImage,
                    Scalr.Method.QUALITY,
                    inputImage.width / size.scale,
                    inputImage.height / size.scale
                )

                val newScaledFile = cacheDir.resolve(originalImg.name)
                ImageIO.write(resizedImage, "jpg", newScaledFile)

                return@Callable newScaledFile
            }
        }

        operator fun get(id: Long, number: Int, size: PageSize): File {
            val files = dir.resolve(id.toString()).listFiles()
                ?: throw FileNotFoundException(id, number)

            val file = files.sortedWith(COMPARATOR).getOrNull(number)
                ?: throw FileNotFoundException(id, number)

            return resolveCache(file, size, id)
        }

        private fun resolveCache(originalImg: File, size: PageSize, id: Long): File {
            if (size == PageSize.ORIGINAL) {
                return originalImg
            }

            val issueCacheDir = cacheDir.resolve("$id-${size.scale}x")
            if (!issueCacheDir.exists()) {
                issueCacheDir.mkdirs()
            }

            val scaledFile = issueCacheDir.listFiles()
                ?.firstOrNull { it.name == originalImg.name }

            if (scaledFile != null) {
                return scaledFile
            }

            val future = pool.submit(resize(originalImg, size, issueCacheDir))
            return runCatching { future.get(10, TimeUnit.SECONDS) }
                .getOrElse { throw ResizeTimeoutException(it) }
        }

        fun deleteFile(id: Long, number: Int) {
            val files = dir.resolve(id.toString()).listFiles()
                ?: throw FileNotFoundException(id, number)

            val file = files.sortedWith(COMPARATOR).getOrNull(number) ?: throw FileNotFoundException(id, number)
            file.delete()

            val scaleDirs = (cacheDir.listFiles() ?: arrayOf<File>())
                .filter { it.name.startsWith("$id-") && it.isDirectory }

            for (scaleDir in scaleDirs) {
                scaleDir.listFiles()
                    ?.find { it.name == file.name }
                    ?.delete()
            }

        }
    }

}