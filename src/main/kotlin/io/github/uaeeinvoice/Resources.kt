package io.github.uaeeinvoice

import java.io.File
import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.zip.ZipFile

public class ChecksumMismatchException(
    public val expected: String,
    public val actual: String,
    public val source: String,
) : IOException("SHA-256 mismatch for $source: expected $expected, got $actual")

public class PintAeResources private constructor(
    public val directory: Path,
    public val sha256: String?,
    public val origin: String,
) {
    public fun schematronXslt(kind: DocumentKind): List<Path> {
        val sub = if (kind == DocumentKind.INVOICE) "trn-invoice" else "trn-creditnote"
        return listOf(
            directory.resolve("$sub/schematron/PINT-UBL-validation-preprocessed.xslt"),
            directory.resolve("$sub/schematron/PINT-jurisdiction-aligned-rules.xslt"),
        ).also { files ->
            files.forEach { require(Files.isRegularFile(it)) { "Missing Schematron artefact: $it" } }
        }
    }

    public fun examples(kind: DocumentKind): List<Path> {
        val sub = if (kind == DocumentKind.INVOICE) "trn-invoice" else "trn-creditnote"
        val dir = directory.resolve("$sub/example")
        if (!Files.isDirectory(dir)) return emptyList()
        return Files.list(dir).use { s -> s.filter { it.toString().endsWith(".xml") }.sorted().toList() }
    }

    public companion object {
        public const val PINT_AE_1_0_4_URL: String = "https://docs.peppol.eu/poac/ae/pint-ae/resources.zip"
        public const val PINT_AE_1_0_4_SHA256: String = "1e8b0bd595c672ac9d6fc886ddd0eb8027cb39a1d26bebdcb1ada37b7eee491f"

        public fun defaultCacheDirectory(): Path {
            val override = System.getenv("UAE_EINVOICE_CACHE")
            if (!override.isNullOrBlank()) return Paths.get(override)
            val home = System.getProperty("user.home")
            return Paths.get(home, ".cache", "uae-einvoice")
        }

        public fun fromPath(path: Path, expectedSha256: String? = null): PintAeResources {
            if (Files.isDirectory(path)) {
                require(expectedSha256 == null) { "A checksum can only be verified for a zip file" }
                return PintAeResources(path.toAbsolutePath(), null, path.toString())
            }
            require(Files.isRegularFile(path)) { "Not a file or directory: $path" }
            val actual = sha256Of(path)
            if (expectedSha256 != null && !actual.equals(expectedSha256, ignoreCase = true)) {
                throw ChecksumMismatchException(expectedSha256, actual, path.toString())
            }
            val target = defaultCacheDirectory().resolve("extracted").resolve(actual)
            if (!Files.isDirectory(target)) extract(path, target)
            return PintAeResources(target, actual, path.toString())
        }

        public fun download(
            cacheDirectory: Path = defaultCacheDirectory(),
            url: String = PINT_AE_1_0_4_URL,
            expectedSha256: String = PINT_AE_1_0_4_SHA256,
        ): PintAeResources {
            val target = cacheDirectory.resolve("extracted").resolve(expectedSha256)
            if (Files.isDirectory(target) && Files.isDirectory(target.resolve("trn-invoice"))) {
                return PintAeResources(target, expectedSha256, url)
            }
            Files.createDirectories(cacheDirectory)
            val tmp = Files.createTempFile(cacheDirectory, "resources-", ".zip")
            try {
                val client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).build()
                val req = HttpRequest.newBuilder(URI.create(url)).GET().build()
                val resp = client.send(req, HttpResponse.BodyHandlers.ofFile(tmp))
                if (resp.statusCode() != 200) throw IOException("Download of $url failed with HTTP ${resp.statusCode()}")
                val actual = sha256Of(tmp)
                if (!actual.equals(expectedSha256, ignoreCase = true)) {
                    throw ChecksumMismatchException(expectedSha256, actual, url)
                }
                val staging = Files.createTempDirectory(cacheDirectory, "extract-")
                try {
                    extract(tmp, staging)
                    Files.createDirectories(target.parent)
                    Files.move(staging, target, StandardCopyOption.ATOMIC_MOVE)
                } catch (e: Exception) {
                    deleteRecursively(staging)
                    if (!Files.isDirectory(target)) throw e
                }
            } finally {
                Files.deleteIfExists(tmp)
            }
            return PintAeResources(target, expectedSha256, url)
        }

        private fun sha256Of(path: Path): String {
            val md = MessageDigest.getInstance("SHA-256")
            Files.newInputStream(path).use { ins ->
                val buf = ByteArray(65536)
                while (true) {
                    val n = ins.read(buf)
                    if (n < 0) break
                    md.update(buf, 0, n)
                }
            }
            return md.digest().joinToString("") { "%02x".format(it) }
        }

        private fun extract(zip: Path, target: Path) {
            Files.createDirectories(target)
            val root = target.toAbsolutePath().normalize()
            ZipFile(zip.toFile()).use { zf ->
                for (entry in zf.entries()) {
                    val out = root.resolve(entry.name).normalize()
                    if (!out.startsWith(root)) throw IOException("Unsafe zip entry: ${entry.name}")
                    if (entry.isDirectory) {
                        Files.createDirectories(out)
                    } else {
                        Files.createDirectories(out.parent)
                        zf.getInputStream(entry).use { Files.copy(it, out, StandardCopyOption.REPLACE_EXISTING) }
                    }
                }
            }
        }

        private fun deleteRecursively(dir: Path) {
            val f: File = dir.toFile()
            f.walkBottomUp().forEach { it.delete() }
        }
    }
}
