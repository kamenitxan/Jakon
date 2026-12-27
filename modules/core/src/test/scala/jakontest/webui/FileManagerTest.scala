package jakontest.webui

import com.google.gson.{JsonObject, JsonParser}
import cz.kamenitxan.jakon.webui.controller.impl.FileManagerController
import cz.kamenitxan.jakon.webui.controller.impl.FileManagerController.REPOSITORY_BASE_PATH
import jakontest.test.{HttpBrowser, TestBase}
import org.apache.commons.io.FileUtils
import org.apache.commons.lang3.SystemUtils
import org.scalatest.DoNotDiscover

import java.io.DataOutputStream
import java.net.http.{HttpClient, HttpRequest, HttpResponse}
import java.net.{HttpURLConnection, URI}
import java.nio.file.{Files, Paths}
import java.util.zip.ZipFile
import scala.io.Source
import scala.util.Using

@DoNotDiscover
class FileManagerTest extends TestBase {
	val prefix = "/admin/files/"


	test("file manager - create folder") { _ =>
		assume(!SystemUtils.IS_OS_WINDOWS)
		val url = URI.create(host + prefix + "createFolderUrl")
		val con = url.toURL.openConnection.asInstanceOf[HttpURLConnection]
		con.setRequestMethod("GET")
		con.setRequestProperty("Content-Type", "application/json;charset=utf-8")

		con.setDoOutput(true)
		val out = new DataOutputStream(con.getOutputStream)
		out.write("{\"action\":\"createFolder\",\"newPath\":\"/basePath/testFolder\"}".getBytes())
		out.flush()

		val resCode = con.getResponseCode
		val res = Source.fromInputStream(con.getInputStream)

		assert(resCode == 200)
		assert(res.nonEmpty) //testFolder
	}

	test("file manager - list") { _ =>
		assume(!SystemUtils.IS_OS_WINDOWS)
		val url = URI.create(host + prefix + "listUrl")
		val con = url.toURL.openConnection.asInstanceOf[HttpURLConnection]
		con.setRequestMethod("GET")
		con.setRequestProperty("Content-Type", "application/json;charset=utf-8")

		con.setDoOutput(true)
		val out = new DataOutputStream(con.getOutputStream)
		out.write("{\"action\":\"list\",\"path\":\"/basePath\"}".getBytes())
		out.flush()

		val resCode = con.getResponseCode
		val res = Source.fromInputStream(con.getInputStream).mkString

		assert(resCode == 200)
		assert(res.nonEmpty)
		assert(res.contains("testFolder"))
	}

	test("file manager - rename dir") { _ =>
		assume(!SystemUtils.IS_OS_WINDOWS)
		val url = URI.create(host + prefix + "rename")
		val con = url.toURL.openConnection.asInstanceOf[HttpURLConnection]
		con.setRequestMethod("GET")
		con.setRequestProperty("Content-Type", "application/json;charset=utf-8")

		con.setDoOutput(true)
		val out = new DataOutputStream(con.getOutputStream)
		out.write("{\"action\":\"rename\",\"item\":\"/basePath/testFolder\",\"newItemPath\":\"/basePath/testFolder2\"}".getBytes())
		out.flush()

		val resCode = con.getResponseCode
		val res = Source.fromInputStream(con.getInputStream).mkString

		assert(resCode == 200)
		assert(res.nonEmpty)
	}

	test("file manager - list renamed") { _ =>
		assume(!SystemUtils.IS_OS_WINDOWS)
		val url = URI.create(host + prefix + "listUrl")
		val con = url.toURL.openConnection.asInstanceOf[HttpURLConnection]
		con.setRequestMethod("GET")
		con.setRequestProperty("Content-Type", "application/json;charset=utf-8")

		con.setDoOutput(true)
		val out = new DataOutputStream(con.getOutputStream)
		out.write("{\"action\":\"list\",\"path\":\"/basePath\"}".getBytes())
		out.flush()

		val resCode = con.getResponseCode
		val res = Source.fromInputStream(con.getInputStream).mkString

		assert(resCode == 200)
		assert(res.nonEmpty)
		assert(res.contains("testFolder2"))
	}

	test("file manager - download nonexistent") { _ =>
		assume(!SystemUtils.IS_OS_WINDOWS)
		val url = URI.create(host + prefix + "downloadFileUrl?action=download&path=%2FbasePath%2FCzech-Republic-Flag.png")
		val con = url.toURL.openConnection.asInstanceOf[HttpURLConnection]
		con.setRequestMethod("GET")
		con.setRequestProperty("Content-Type", "application/json;charset=utf-8")

		val resCode = con.getResponseCode
		// TODO: fix
		assert(resCode == 200 || resCode == 404)
	}

	test("file manager - download multiple nonexistent") { _ =>
		assume(!SystemUtils.IS_OS_WINDOWS)
		val url = URI.create(host + prefix
		  + "downloadMultipleFileUrl?action=downloadMultiple&toFilename=test.zip&items%5B%5D=%2FbasePath%2Fnope.png&items%5B%5D=%2FbasePath%2Fnope2.png")
		val con = url.toURL.openConnection.asInstanceOf[HttpURLConnection]
		con.setRequestMethod("GET")
		con.setRequestProperty("Content-Type", "application/json;charset=utf-8")

		val resCode = con.getResponseCode
		// TODO: fix
		assert(resCode == 200 || resCode == 404)
	}


	val CR = 0x0D
	val LF = 0x0A

	test("file manager - upload") { _ =>
		assume(!SystemUtils.IS_OS_WINDOWS)
		val url = URI.create(host + prefix + "uploadUrl")
		val con = url.toURL.openConnection.asInstanceOf[HttpURLConnection]
		con.setRequestMethod("POST")
		con.setRequestProperty("Content-Type", "multipart/form-data; boundary=---------------------------1778331513440480241804387961")
		con.setRequestProperty("Content-Lenght", "346")
		val fd = "-----------------------------1778331513440480241804387961\r\nContent-Disposition: form-data; name=\"destination\"\r\n\r\n/basePath\r\n-----------------------------1778331513440480241804387961\r\nContent-Disposition: form-data; name=\"file-0\"; filename=\"test.txt\"\r\nContent-Type: text/plain\r\n\r\ntestupload\r\n\r\n-----------------------------1778331513440480241804387961--\r\n"

		con.setDoInput(true)
		con.setDoOutput(true)
		val out = new DataOutputStream(con.getOutputStream)

		out.write(fd.getBytes())

		out.flush()

		val resCode = con.getResponseCode
		val res = Source.fromInputStream(con.getInputStream).mkString

		assert(resCode == 200)
		assert(res.nonEmpty)
		assert(res.contains("\"success\":true"))
	}

	test("file manager - download multiple") { _ =>
		assume(!SystemUtils.IS_OS_WINDOWS)
		val url = URI.create(host + prefix
		  + "downloadMultipleFileUrl?action=downloadMultiple&toFilename=test.zip&items%5B%5D=%2FbasePath%2Ftest.txt&items%5B%5D=%2FbasePath%2Fnope2.png")
		val con = url.toURL.openConnection.asInstanceOf[HttpURLConnection]
		con.setRequestMethod("GET")
		con.setRequestProperty("Content-Type", "application/json;charset=utf-8")

		val resCode = con.getResponseCode
		assert(resCode == 200)
	}


	test("file manager - rename file") { _ =>
		assume(!SystemUtils.IS_OS_WINDOWS)
		val url = URI.create(host + prefix + "renameUrl")
		val con = url.toURL.openConnection.asInstanceOf[HttpURLConnection]
		con.setRequestMethod("POST")
		con.setRequestProperty("Content-Type", "application/json;charset=utf-8")


		con.setDoOutput(true)
		val out = new DataOutputStream(con.getOutputStream)
		out.write("{\"action\":\"rename\",\"item\":\"/basePath/test.txt\",\"newItemPath\":\"/basePath/test2.txt\"}".getBytes())
		out.flush()

		val resCode = con.getResponseCode
		val res = Source.fromInputStream(con.getInputStream).mkString

		assert(resCode == 200)
		assert(res.nonEmpty)
		assert(res.contains("\"success\":true"))
	}

	test("file manager - get content") { _ =>
		assume(!SystemUtils.IS_OS_WINDOWS)
		val url = URI.create(host + prefix + "getContentUrl")
		val con = url.toURL.openConnection.asInstanceOf[HttpURLConnection]
		con.setRequestMethod("POST")
		con.setRequestProperty("Content-Type", "application/json;charset=utf-8")


		con.setDoOutput(true)
		val out = new DataOutputStream(con.getOutputStream)
		out.write("{\"action\":\"getContent\",\"item\":\"/basePath/test2.txt\"}".getBytes())
		out.flush()

		val resCode = con.getResponseCode
		val res = Source.fromInputStream(con.getInputStream).mkString

		assert(resCode == 200)
		assert(res.nonEmpty)
		assert(res.contains("testupload"))
	}

	test("file manager - edit") { _ =>
		assume(!SystemUtils.IS_OS_WINDOWS)
		val url = URI.create(host + prefix + "editUrl")
		val con = url.toURL.openConnection.asInstanceOf[HttpURLConnection]
		con.setRequestMethod("POST")
		con.setRequestProperty("Content-Type", "application/json;charset=utf-8")


		con.setDoOutput(true)
		val out = new DataOutputStream(con.getOutputStream)
		out.write(
			"""{"action":"edit",
			  |"content":"test edit",
			  |"item":"basePath/test2.txt"}""".stripMargin.getBytes())
		out.flush()

		val resCode = con.getResponseCode
		val res = Source.fromInputStream(con.getInputStream).mkString

		assert(resCode == 200)
		assert(res.nonEmpty)
		assert(res.contains("\"success\":true"))
	}

	test("file manager - move") { _ =>
		assume(!SystemUtils.IS_OS_WINDOWS)
		val url = URI.create(host + prefix + "editUrl")
		val con = url.toURL.openConnection.asInstanceOf[HttpURLConnection]
		con.setRequestMethod("POST")
		con.setRequestProperty("Content-Type", "application/json;charset=utf-8")


		con.setDoOutput(true)
		val out = new DataOutputStream(con.getOutputStream)
		out.write(
			"""{"action":"move",
			  |"newPath":"/basePath/testFolder2",
			  |"items":["basePath/test2.txt"]}""".stripMargin.getBytes())
		out.flush()

		val resCode = con.getResponseCode
		val res = Source.fromInputStream(con.getInputStream).mkString

		assert(resCode == 200)
		assert(res.nonEmpty)
		assert(res.contains("\"success\":true"))
	}

	test("file manager - copy") { _ =>
		assume(!SystemUtils.IS_OS_WINDOWS)
		val url = URI.create(host + prefix + "copyUrl")
		val con = url.toURL.openConnection.asInstanceOf[HttpURLConnection]
		con.setRequestMethod("POST")
		con.setRequestProperty("Content-Type", "application/json;charset=utf-8")


		con.setDoOutput(true)
		val out = new DataOutputStream(con.getOutputStream)
		out.write(
			"""{"action":"copy",
			  |"newPath":"/basePath/testFolder2/",
			  |"singleFilename":"test2-copy.txt",
			  |"items":["basePath/testFolder2/test2.txt"]}""".stripMargin.getBytes())
		out.flush()

		val resCode = con.getResponseCode
		val res = Source.fromInputStream(con.getInputStream).mkString

		assert(resCode == 200)
		assert(res.nonEmpty)
		assert(res.contains("\"success\":true"))
	}

	test("file manager - list moved + copied") { _ =>
		assume(!SystemUtils.IS_OS_WINDOWS)
		val url = URI.create(host + prefix + "listUrl")
		val con = url.toURL.openConnection.asInstanceOf[HttpURLConnection]
		con.setRequestMethod("GET")
		con.setRequestProperty("Content-Type", "application/json;charset=utf-8")

		con.setDoOutput(true)
		val out = new DataOutputStream(con.getOutputStream)
		out.write("""{"action":"list","path":"/basePath/testFolder2"}""".getBytes())
		out.flush()

		val resCode = con.getResponseCode
		val res = Source.fromInputStream(con.getInputStream).mkString

		assert(resCode == 200)
		assert(res.nonEmpty)
		assert(res.contains("test2.txt"))
		assert(res.contains("test2-copy.txt"))
	}

	test("file manager - compress same name") { _ =>
		assume(!SystemUtils.IS_OS_WINDOWS)
		val url = URI.create(host + prefix + "compressUrl")
		val con = url.toURL.openConnection.asInstanceOf[HttpURLConnection]
		con.setRequestMethod("POST")
		con.setRequestProperty("Content-Type", "application/json;charset=utf-8")


		con.setDoOutput(true)
		val out = new DataOutputStream(con.getOutputStream)
		out.write(
			"""{"action":"compress",
			  |"items":["/basePath/testFolder2"],
			  |"destination":"/basePath",
			  |"compressedFilename":"testFolder2"}""".stripMargin.getBytes())
		out.flush()

		val resCode = con.getResponseCode
		val res = Source.fromInputStream(con.getInputStream).mkString

		assert(resCode == 200)
		assert(res.nonEmpty)
		assert(res.contains("\"success\":false"))
	}

	test("file manager - compress") { _ =>
		assume(!SystemUtils.IS_OS_WINDOWS)
		val url = URI.create(host + prefix + "compressUrl")
		val con = url.toURL.openConnection.asInstanceOf[HttpURLConnection]
		con.setRequestMethod("POST")
		con.setRequestProperty("Content-Type", "application/json;charset=utf-8")


		con.setDoOutput(true)
		val out = new DataOutputStream(con.getOutputStream)
		out.write(
			"""{"action":"compress",
			  |"items":["/basePath/testFolder2"],
			  |"destination":"/basePath",
			  |"compressedFilename":"testFolder2.zip"}""".stripMargin.getBytes())
		out.flush()

		val resCode = con.getResponseCode
		val res = Source.fromInputStream(con.getInputStream).mkString

		assert(resCode == 200)
		assert(res.nonEmpty)
		assert(res.contains("\"success\":true"))
	}

	test("file manager - delete file") { _ =>
		assume(!SystemUtils.IS_OS_WINDOWS)
		val url = URI.create(host + prefix + "getContentUrl")
		val con = url.toURL.openConnection.asInstanceOf[HttpURLConnection]
		con.setRequestMethod("POST")
		con.setRequestProperty("Content-Type", "application/json;charset=utf-8")


		con.setDoOutput(true)
		val out = new DataOutputStream(con.getOutputStream)
		out.write("{\"action\":\"remove\",\"items\":[\"/basePath/testFolder2/test2.txt\", \"/basePath/testFolder2.zip\"]}".getBytes())
		out.flush()

		val resCode = con.getResponseCode
		val res = Source.fromInputStream(con.getInputStream).mkString

		assert(resCode == 200)
		assert(res.nonEmpty)
		assert(res.contains("\"success\":true"))
	}


	test("file manager - remove folder") { _ =>
		assume(!SystemUtils.IS_OS_WINDOWS)
		val url = URI.create(host + prefix + "remove")
		val con = url.toURL.openConnection.asInstanceOf[HttpURLConnection]
		con.setRequestMethod("GET")
		con.setRequestProperty("Content-Type", "application/json;charset=utf-8")

		con.setDoOutput(true)
		val out = new DataOutputStream(con.getOutputStream)
		out.write("{\"action\":\"remove\",\"items\":[\"/basePath/testFolder2\"]}".getBytes())
		out.flush()

		val resCode = con.getResponseCode
		val res = Source.fromInputStream(con.getInputStream).mkString

		assert(resCode == 200)
		assert(res.nonEmpty)
	}

	test("file manager - list removed") { _ =>
		assume(!SystemUtils.IS_OS_WINDOWS)
		val url = URI.create(host + prefix + "listUrl")
		val con = url.toURL.openConnection.asInstanceOf[HttpURLConnection]
		con.setRequestMethod("GET")
		con.setRequestProperty("Content-Type", "application/json;charset=utf-8")

		con.setDoOutput(true)
		val out = new DataOutputStream(con.getOutputStream)
		out.write("{\"action\":\"list\",\"path\":\"/basePath\"}".getBytes())
		out.flush()

		val resCode = con.getResponseCode
		val res = Source.fromInputStream(con.getInputStream).mkString

		assert(resCode == 200)
		assert(res.nonEmpty)
		assert(!res.contains("testFolder2"))
	}

	test("file manager - change permission") { _ =>
		assume(!SystemUtils.IS_OS_WINDOWS)
		val url = URI.create(host + prefix + "permissionsUrl")
		val con = url.toURL.openConnection.asInstanceOf[HttpURLConnection]
		con.setRequestMethod("POST")
		con.setRequestProperty("Content-Type", "application/json;charset=utf-8")


		con.setDoOutput(true)
		val out = new DataOutputStream(con.getOutputStream)
		out.write(
			"""{"action":"changePermissions",
			  |"perms":"rw-rw-r--",
			  |"permsCode":"664",
			  |"items":["/basePath/test2.txt"]}""".stripMargin.getBytes())
		out.flush()

		val resCode = con.getResponseCode
		val res = Source.fromInputStream(con.getInputStream).mkString

		assert(resCode == 200)
		assert(res.nonEmpty)
		assert(res.contains("\"success\":false"))
	}

	private val Secret = "secret content"
	private val outside = Paths.get("fmOutside")
	private val secretFile = outside.resolve("secret.txt")
	private val inside = Paths.get(REPOSITORY_BASE_PATH, "basePath", "fmPathTest")
	private val insideFile = inside.resolve("file.txt")

	/** Runs the test with one file in upload directory and one outside of it. */
	private def withFiles(test: => Unit): Unit = {
		def clean(): Unit = Seq(outside, inside).foreach(d => FileUtils.deleteQuietly(d.toFile))

		clean()
		Files.createDirectories(outside)
		Files.writeString(secretFile, Secret)
		Files.createDirectories(inside)
		Files.writeString(insideFile, "inside")
		try {
			test
		} finally {
			clean()
		}
	}

	private def send(contentType: String, body: String): String = {
		val request = HttpRequest.newBuilder(URI.create(new HttpBrowser().host + "/admin/files/test"))
			.header("Content-Type", contentType)
			.POST(HttpRequest.BodyPublishers.ofString(body))
			.build()
		HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString()).body()
	}

	private def call(json: String): String = send("application/json;charset=utf-8", json)

	private def isSuccess(response: String): Boolean = {
		JsonParser.parseString(response).getAsJsonObject.get("result") match {
			case o: JsonObject => o.get("success").getAsBoolean
			case _ => true
		}
	}

	private def assertRefused(json: String): Unit = {
		val response = call(json)
		assert(!isSuccess(response), json)
		assert(response.contains("Invalid path"), json)
		assertUntouched(json)
	}

	private def assertUntouched(clue: String): Unit = {
		assert(outside.toFile.list().toSeq == Seq("secret.txt"), clue)
		assert(Files.readString(secretFile) == Secret, clue)
		assert(Files.readString(insideFile) == "inside", clue)
	}

	test("file manager - path is resolved only inside of upload directory") { _ =>
		val file = Paths.get(REPOSITORY_BASE_PATH, "basePath", "a.txt")
		Seq("/basePath/a.txt", "basePath/a.txt", "/basePath/x/../a.txt", s"../$REPOSITORY_BASE_PATH/basePath/a.txt")
			.foreach(p => assert(FileManagerController.resolvePath(p).contains(file), p))
		Seq("", "/").foreach(p => assert(FileManagerController.resolvePath(p).contains(Paths.get(REPOSITORY_BASE_PATH)), p))

		Seq("..", "/..", "../a.txt", "/basePath/../../a.txt", s"../${REPOSITORY_BASE_PATH}2/a.txt", "a\u0000.txt", null)
			.foreach(p => assert(FileManagerController.resolvePath(p).isEmpty, s"path: $p"))
	}

	test("file manager - files outside of upload directory can't be read") { _ =>
		withFiles {
			val browser = new HttpBrowser
			val prefix = "/admin/files/test?action="
			val valid = browser.get(prefix + "download&path=/basePath/fmPathTest/file.txt")
			assert(valid.statusCode() == 200)
			assert(valid.body() == "inside")

			assert(browser.get(prefix + "download&path=../fmOutside/secret.txt").statusCode() == 404)
			assert(browser.get(prefix + "downloadMultiple&toFilename=a.zip&items%5B%5D=/basePath/fmPathTest/file.txt"
				+ "&items%5B%5D=../fmOutside/secret.txt").statusCode() == 404)

			assert(call("""{"action":"list","path":"/basePath/fmPathTest"}""").contains("file.txt"))
			assertRefused("""{"action":"list","path":"/../fmOutside"}""")
			assertRefused("""{"action":"getContent","item":"/../fmOutside/secret.txt"}""")
		}
	}

	test("file manager - files outside of upload directory can't be changed") { _ =>
		assume(!SystemUtils.IS_OS_WINDOWS)
		withFiles {
			val in = "/basePath/fmPathTest"
			Seq(
				"""{"action":"createFolder","newPath":"/../fmOutside/new"}""",
				"""{"action":"edit","item":"/../fmOutside/secret.txt","content":"changed"}""",
				"""{"action":"rename","item":"/../fmOutside/secret.txt","newItemPath":"/basePath/fmPathTest/stolen.txt"}""",
				s"""{"action":"rename","item":"$in/file.txt","newItemPath":"/../fmOutside/new.txt"}""",
				s"""{"action":"move","items":["/../fmOutside/secret.txt"],"newPath":"$in"}""",
				s"""{"action":"move","items":["$in/file.txt"],"newPath":"/../fmOutside"}""",
				s"""{"action":"copy","items":["/../fmOutside/secret.txt"],"newPath":"$in","singleFilename":"stolen.txt"}""",
				s"""{"action":"copy","items":["$in/file.txt"],"newPath":"/../fmOutside","singleFilename":"new.txt"}""",
				// valid item is not removed when another one is refused
				s"""{"action":"remove","items":["$in/file.txt","/../fmOutside/secret.txt"]}""",
				s"""{"action":"compress","items":["/../fmOutside"],"destination":"$in","compressedFilename":"a.zip"}""",
				s"""{"action":"compress","items":["$in/file.txt"],"destination":"/../fmOutside","compressedFilename":"a.zip"}""",
				s"""{"action":"compress","items":["$in/file.txt"],"destination":"$in","compressedFilename":"../../../fmOutside/a.zip"}""",
				s"""{"action":"compress","items":["$in/file.txt"],"destination":"$in","compressedFilename":"${secretFile.toAbsolutePath.resolveSibling("a.zip")}"}"""
			).foreach(assertRefused)
			assert(inside.toFile.list().toSeq == Seq("file.txt"))
		}
	}

	test("file manager - encoded characters in name of compressed file are not decoded") { _ =>
		assume(!SystemUtils.IS_OS_WINDOWS)
		withFiles {
			val name = "%2e%2e%2f%2e%2e%2f%2e%2e%2ffmOutside%2fa.zip"
			assert(isSuccess(call(
				s"""{"action":"compress","items":["/basePath/fmPathTest/file.txt"],"destination":"/basePath/fmPathTest","compressedFilename":"$name"}""")))
			assertUntouched(name)
			Using.resource(new ZipFile(inside.resolve(name).toFile))(zip => assert(zip.getEntry("file.txt") != null))
		}
	}

	private def upload(destination: String, fileName: String): String = {
		val boundary = "fmPathTestBoundary"
		val body = Seq(s"--$boundary", "Content-Disposition: form-data; name=\"destination\"", "", destination,
			s"--$boundary", s"Content-Disposition: form-data; name=\"file-0\"; filename=\"$fileName\"", "Content-Type: text/plain", "",
			"uploaded", s"--$boundary--", "").mkString("\r\n")
		send(s"multipart/form-data; boundary=$boundary", body)
	}

	test("file manager - file can't be uploaded outside of upload directory") { _ =>
		assume(!SystemUtils.IS_OS_WINDOWS)
		withFiles {
			assert(isSuccess(upload("/basePath/fmPathTest", "uploaded.txt")))
			assert(Files.readString(inside.resolve("uploaded.txt")) == "uploaded")

			val refused = upload("/../fmOutside", "new.txt")
			assert(!isSuccess(refused))
			assert(refused.contains("Invalid path"))
			assertUntouched("destination")

			// path in the file name is either removed by the server or refused
			Seq("new.txt", "secret.txt").foreach(name => {
				upload("/basePath/fmPathTest", s"../../../fmOutside/$name")
				assertUntouched(name)
			})
		}
	}
}
