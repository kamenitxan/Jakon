package jakontest.webui

import cz.kamenitxan.jakon.core.configuration.{DeployMode, Settings}
import cz.kamenitxan.jakon.core.database.DBHelper
import cz.kamenitxan.jakon.core.model.{AclRule, JakonObject, JakonUser, KeyValueEntity, Page}
import cz.kamenitxan.jakon.core.service.UserService
import cz.kamenitxan.jakon.utils.security.{AuthUtils, CsrfProtection, LoginAttemptLimiter}
import jakontest.test.HttpBrowser
import jakontest.test.HttpBrowser.location
import jakontest.utils.entity.{TestM2MOwner, TestM2MTag, TestObject, TestStandaloneFk}
import org.scalatest.DoNotDiscover
import org.scalatest.funsuite.AnyFunSuite

import java.util.UUID

/** Admin object CRUD edge cases, authorization, login and CSRF. */
@DoNotDiscover
class AdminAccessTest extends AnyFunSuite {

	private val Password = "password123"

	private def unique(prefix: String) = prefix + UUID.randomUUID().toString.take(8)

	private def queryInt(sql: String, param: Any): Int = DBHelper.withDbConnection(conn => {
		val stmt = conn.prepareStatement(sql)
		stmt.setString(1, String.valueOf(param))
		val rs = stmt.executeQuery()
		val res = if (rs.next()) rs.getInt(1) else 0
		stmt.close()
		res
	})

	private def createUser(adminAllowed: Boolean, enabled: Boolean = true, masterAdmin: Boolean = false, allowed: Seq[Class[?]] = Seq.empty): JakonUser = {
		val acl = new AclRule
		acl.name = unique("acl")
		acl.adminAllowed = adminAllowed
		acl.masterAdmin = masterAdmin
		allowed.foreach(c => acl.allowedControllers.add(c.getCanonicalName))
		acl.create()

		val user = new JakonUser
		user.username = unique("user")
		user.email = user.username + "@example.com"
		user.password = Password
		user.enabled = enabled
		user.acl = acl
		user.create()
		user
	}

	private def createTag(name: String): TestM2MTag = {
		val tag = new TestM2MTag
		tag.name = name
		tag.create()
		tag
	}

	private def tagIds(ownerId: Int): Set[Int] = DBHelper.withDbConnection(conn => {
		val stmt = conn.prepareStatement("SELECT testM2MTag_id FROM TestM2MOwnerTestM2MTag WHERE testM2MOwner_id = ?")
		stmt.setInt(1, ownerId)
		val rs = stmt.executeQuery()
		val ids = Iterator.continually(rs).takeWhile(_.next()).map(_.getInt(1)).toSet
		stmt.close()
		ids
	})

	test("ManyToMany relation is saved, loaded and updated through admin") {
		val browser = new HttpBrowser
		val red = createTag("red")
		val blue = createTag("blue")
		val name = unique("owner")

		val created = browser.post("/admin/object/create/TestM2MOwner?save_and_new=true",
			"name" -> name, "tags" -> red.id.toString, "tags" -> blue.id.toString)
		assert(location(created).startsWith("/admin/object/create/TestM2MOwner"))
		val ownerId = queryInt("SELECT id FROM TestM2MOwner WHERE name = ?", name)
		assert(ownerId > 0)
		assert(tagIds(ownerId) == Set(red.id, blue.id))

		// relation is loaded with the owner
		val loaded = DBHelper.withDbConnection(implicit conn => {
			val stmt = conn.prepareStatement("SELECT * FROM JakonObject JOIN TestM2MOwner ON TestM2MOwner.id = JakonObject.id WHERE TestM2MOwner.id = ?")
			stmt.setInt(1, ownerId)
			DBHelper.selectSingleDeep(stmt)(conn, classOf[TestM2MOwner])
		})
		assert(loaded.tags.map(_.name).toSet == Set("red", "blue"))

		assert(browser.get(s"/admin/object/TestM2MOwner/$ownerId").statusCode() == 200)
		assert(browser.get("/admin/object/TestM2MOwner").statusCode() == 200)

		val updated = browser.post(s"/admin/object/TestM2MOwner/$ownerId", "name" -> name, "tags" -> blue.id.toString)
		assert(location(updated).startsWith("/admin/object/TestM2MOwner"))
		assert(tagIds(ownerId) == Set(blue.id))
	}

	test("object referenced by KeyValueEntity can not be deleted") {
		val browser = new HttpBrowser
		val obj = new TestObject
		obj.create()
		val kv = new KeyValueEntity
		kv.name = unique("kv")
		kv.value = obj.id.toString
		kv.create()

		val resp = browser.get(s"/admin/object/delete/TestObject/${obj.id}")
		assert(location(resp).startsWith("/admin/object/TestObject"))
		assert(queryInt("SELECT COUNT(*) FROM JakonObject WHERE id = ?", obj.id) == 1)
	}

	test("creating object violating UNIQUE constraint redirects back to create form") {
		val browser = new HttpBrowser
		val name = unique("kv")
		assert(location(browser.post("/admin/object/create/KeyValueEntity", "name" -> name, "value" -> "1")).startsWith("/admin/object/KeyValueEntity"))
		val resp = browser.post("/admin/object/create/KeyValueEntity", "name" -> name, "value" -> "2")
		assert(location(resp).startsWith("/admin/object/create/KeyValueEntity"))
		assert(queryInt("SELECT COUNT(*) FROM KeyValueEntity WHERE name = ?", name) == 1)
	}

	test("unknown object returns 404") {
		val browser = new HttpBrowser
		assert(browser.get("/admin/object/NonExistentObject").statusCode() == 404)
		assert(browser.get("/admin/object/create/NonExistentObject").statusCode() == 404)
	}

	test("admin user without access to object controller gets unauthorized page") {
		val user = createUser(adminAllowed = true)
		val browser = new HttpBrowser
		assert(location(browser.login(user.email, Password)).startsWith("/admin/index"))

		val obj = new TestObject
		obj.create()
		val unauthorized = "You are not permitted to access TestObject"
		assert(browser.get("/admin/object/TestObject").body().contains(unauthorized))
		assert(browser.get("/admin/object/create/TestObject").body().contains(unauthorized))
		assert(browser.get(s"/admin/object/TestObject/${obj.id}").body().contains(unauthorized))
		assert(browser.post(s"/admin/object/TestObject/${obj.id}", "string" -> "changed").body().contains(unauthorized))
		assert(browser.get(s"/admin/object/delete/TestObject/${obj.id}").body().contains(unauthorized))
		assert(queryInt("SELECT COUNT(*) FROM JakonObject WHERE id = ?", obj.id) == 1)
	}

	test("object of another type can not be changed or deleted") {
		val user = createUser(adminAllowed = true, allowed = Seq(classOf[TestM2MTag]))
		val victim = createUser(adminAllowed = true)
		val browser = loggedIn(user)

		assert(browser.get(s"/admin/object/delete/TestM2MTag/${victim.id}").statusCode() == 404)
		assert(queryInt("SELECT COUNT(*) FROM JakonUser WHERE id = ?", victim.id) == 1)
		assert(browser.post(s"/admin/object/TestM2MTag/${victim.id}", "published" -> "false", "url" -> "changed").statusCode() == 404)
		assert(queryInt("SELECT COUNT(*) FROM JakonObject WHERE published = 1 AND id = ?", victim.id) == 1)

		// allowed type still can be changed and deleted
		val obj = createTag("original")
		assert(browser.post(s"/admin/object/TestM2MTag/${obj.id}", "name" -> "changed").statusCode() == 302)
		assert(queryInt("SELECT COUNT(*) FROM TestM2MTag WHERE name = 'changed' AND id = ?", obj.id) == 1)
		assert(browser.get(s"/admin/object/delete/TestM2MTag/${obj.id}").statusCode() == 302)
		assert(queryInt("SELECT COUNT(*) FROM JakonObject WHERE id = ?", obj.id) == 0)
	}

	test("order of objects can not be changed without access to them") {
		def createPage(): Page = {
			val page = new Page
			page.title = unique("page")
			page.create()
			page
		}
		def order(page: Page): Int = queryInt("SELECT objectOrder FROM Page WHERE id = ?", page.id)
		def position(page: Page): Int = queryInt("SELECT COUNT(*) FROM Page WHERE objectOrder <= (SELECT objectOrder FROM Page WHERE id = ?)", page.id)

		createPage()
		val page = createPage()
		val original = order(page)
		val path = s"/admin/object/moveUp/Page/${page.id}?currentOrder=${position(page)}"

		val unauthorized = loggedIn(createUser(adminAllowed = true)).get(path)
		assert(unauthorized.body().contains("You are not permitted to access Page"))
		assert(order(page) == original)

		val browser = loggedIn(createUser(adminAllowed = true, allowed = Seq(classOf[Page])))
		assert(browser.get(path).statusCode() == 302)
		assert(order(page) < original)
		assert(browser.get("/admin/object/moveUp/Page/999999?currentOrder=2").statusCode() == 404)
	}

	test("change of standalone object does not affect other object with the same id") {
		// JakonObject row with the same id belongs to another object
		def createStandalone(): TestStandaloneFk = {
			val obj = new TestStandaloneFk
			obj.name = unique("standalone")
			obj.create()
			obj
		}
		def publishedWithSameId(obj: JakonObject): Int = queryInt("SELECT COUNT(*) FROM JakonObject WHERE published = 1 AND id = ?", obj.id)
		def count(obj: JakonObject): Int = queryInt("SELECT COUNT(*) FROM TestStandaloneFk WHERE id = ?", obj.id)

		val browser = loggedIn(createUser(adminAllowed = true, allowed = Seq(classOf[TestStandaloneFk])))
		var obj = createStandalone()
		while (publishedWithSameId(obj) == 0) obj = createStandalone()

		val name = unique("changed")
		assert(browser.post(s"/admin/object/TestStandaloneFk/${obj.id}", "name" -> name, "published" -> "false").statusCode() == 302)
		assert(queryInt("SELECT id FROM TestStandaloneFk WHERE name = ?", name) == obj.id)
		assert(publishedWithSameId(obj) == 1)

		assert(browser.get(s"/admin/object/delete/TestStandaloneFk/${obj.id}").statusCode() == 302)
		assert(count(obj) == 0)
		assert(publishedWithSameId(obj) == 1)

		var direct = createStandalone()
		while (publishedWithSameId(direct) == 0) direct = createStandalone()
		direct.delete()
		assert(count(direct) == 0)
		assert(publishedWithSameId(direct) == 1)
	}

	test("login of unknown, disabled and non admin user does not enter administration") {
		val browser = new HttpBrowser
		assert(location(browser.login("nobody@example.com", Password)).isEmpty)

		val disabled = createUser(adminAllowed = true, enabled = false)
		assert(location(browser.login(disabled.email, Password)).isEmpty)

		val nonAdmin = createUser(adminAllowed = false)
		assert(location(browser.login(nonAdmin.email, Password)).isEmpty)
	}

	test("login does not reveal whether the account exists") {
		val browser = new HttpBrowser(Some("203.0.113.5"))
		val enabled = createUser(adminAllowed = true)
		val disabled = createUser(adminAllowed = true, enabled = false)

		val wrongPassword = browser.login(enabled.email, "wrong").body()
		assert(browser.login(unique("unknown") + "@example.com", "wrong").body() == wrongPassword)
		assert(browser.login(disabled.email, "wrong").body() == wrongPassword)
		// owner of disabled account still gets the reason
		assert(browser.login(disabled.email, Password).body() != wrongPassword)
	}


	private def loadUser(id: Int): JakonUser = DBHelper.withDbConnection(implicit conn => UserService.getById(id))

	private def loggedIn(user: JakonUser): HttpBrowser = {
		val browser = new HttpBrowser
		assert(location(browser.login(user.email, Password)).startsWith("/admin/index"))
		browser
	}

	test("user can edit own profile but not its role or account state") {
		val user = createUser(adminAllowed = true)
		val masterAdmin = createUser(adminAllowed = true, masterAdmin = true)
		val browser = loggedIn(user)

		val form = browser.get("/admin/profile").body()
		assert(form.contains("name=\"firstName\""))
		Seq("acl", "enabled", "emailConfirmed", "published").foreach(f => assert(!form.contains(s"name=\"$f\"")))

		val resp = browser.post("/admin/profile", "firstName" -> "Changed", "acl" -> masterAdmin.acl.id.toString,
			"emailConfirmed" -> "true", "enabled" -> "false", "id" -> masterAdmin.id.toString)
		assert(resp.statusCode() == 302)

		val saved = loadUser(user.id)
		assert(saved.firstName == "Changed")
		assert(saved.acl.id == user.acl.id)
		assert(saved.enabled)
		assert(!saved.emailConfirmed)
		assert(loadUser(masterAdmin.id).firstName != "Changed")
		// change is visible in the current session
		assert(browser.get("/admin/profile").body().contains("Changed"))
	}

	test("saving profile does not restore role removed during the session") {
		val user = createUser(adminAllowed = true, masterAdmin = true)
		val limited = createUser(adminAllowed = true)
		val browser = loggedIn(user)

		val changed = loadUser(user.id)
		changed.acl = limited.acl
		changed.update()

		assert(browser.post("/admin/profile", "firstName" -> "Changed").statusCode() == 302)
		assert(loadUser(user.id).acl.id == limited.acl.id)
	}

	test("password is changed in profile only when a new one is sent") {
		val user = createUser(adminAllowed = true)
		val browser = loggedIn(user)
		val newPassword = "newPassword456"

		val originalHash = loadUser(user.id).password
		// form sends stored hash back when password is not changed
		browser.post("/admin/profile", "password" -> originalHash, "firstName" -> "Changed")
		assert(loadUser(user.id).password == originalHash)
		assert(loadUser(user.id).firstName == "Changed")

		browser.post("/admin/profile", "password" -> newPassword)
		assert(AuthUtils.checkPassword(newPassword, loadUser(user.id).password))
	}

	test("account is locked after too many wrong passwords only for the address they came from") {
		val user = createUser(adminAllowed = true)
		val attacker = new HttpBrowser(Some("203.0.113.1"))
		(1 to 5).foreach(_ => assert(location(attacker.login(user.email, "wrong")).isEmpty))
		// correct password is refused while account is locked
		assert(location(attacker.login(user.email.toUpperCase, Password)).isEmpty)
		assert(location(attacker.login(user.email, Password)).isEmpty)

		val owner = new HttpBrowser(Some("203.0.113.2"))
		assert(location(owner.login(user.email, Password)).startsWith("/admin/index"))
	}

	test("login is refused after too many wrong passwords to different accounts") {
		val user = createUser(adminAllowed = true)
		val attacker = new HttpBrowser(Some("203.0.113.3"))
		(1 to LoginAttemptLimiter.MaxAttemptsPerIp).foreach(i => attacker.login(s"${unique("unknown")}$i@example.com", "wrong"))
		assert(location(attacker.login(user.email, Password)).isEmpty)
		assert(location(new HttpBrowser(Some("203.0.113.4")).login(user.email, Password)).startsWith("/admin/index"))
	}

	test("refused login attempts do not prolong the lock") {
		var time = 0L
		val limiter = new LoginAttemptLimiter(() => time)
		(1 to LoginAttemptLimiter.MaxAttemptsPerAccount).foreach(_ => assert(limiter.tryAttempt("a@example.com", "ip")))
		time = LoginAttemptLimiter.WindowMillis - 1
		assert(!limiter.tryAttempt("a@example.com", "ip"))
		time = LoginAttemptLimiter.WindowMillis
		assert(limiter.tryAttempt("a@example.com", "ip"))
	}

	test("successful login resets only attempts to the same account") {
		val limiter = new LoginAttemptLimiter(() => 0L)
		def fail(account: Int): Boolean = limiter.tryAttempt(s"$account@example.com", "ip")
		// own account of the attacker can't be used to reset attempts to other accounts
		(1 until LoginAttemptLimiter.MaxAttemptsPerIp).foreach(i => {
			assert(fail(i))
			assert(limiter.tryAttempt("own@example.com", "ip"))
			limiter.succeeded("own@example.com", "ip")
		})
		assert(fail(100))
		assert(!fail(101))
		assert(!limiter.tryAttempt("own@example.com", "ip"))
	}

	test("addresses from one IPv6 network share the login limit") {
		val user = createUser(adminAllowed = true)
		(1 to 5).foreach(i => new HttpBrowser(Some(s"2001:db8:1:2::$i")).login(user.email, "wrong"))
		assert(location(new HttpBrowser(Some("2001:db8:1:2:a::1")).login(user.email, Password)).isEmpty)
		assert(location(new HttpBrowser(Some("2001:db8:1:3::1")).login(user.email, Password)).startsWith("/admin/index"))
	}


	test("CSRF token is required for admin POST of logged in user outside DEVEL mode") {
		val user = createUser(adminAllowed = true, masterAdmin = true)
		val browser = new HttpBrowser
		assert(location(browser.login(user.email, Password)).startsWith("/admin/index"))

		val original = Settings.getDeployMode
		Settings.setDeployMode(DeployMode.PRODUCTION)
		try {
			val forbidden = browser.post("/admin/object/create/KeyValueEntity", "name" -> unique("kv"), "value" -> "1")
			assert(forbidden.statusCode() == 403)

			// token is rendered into admin pages
			val page = browser.get("/admin/object/create/KeyValueEntity").body()
			val token = "name=\"_csrf\" value=\"([^\"]+)\"".r.findFirstMatchIn(page).map(_.group(1))
			assert(token.isDefined)
			val name = unique("kv")
			val allowed = browser.post("/admin/object/create/KeyValueEntity", CsrfProtection.FormParam -> token.get, "name" -> name, "value" -> "1")
			assert(allowed.statusCode() == 302)
			assert(queryInt("SELECT COUNT(*) FROM KeyValueEntity WHERE name = ?", name) == 1)

			// logged in admin opening login page is redirected to dashboard
			assert(location(browser.get("/admin")).startsWith("/admin/index"))
		} finally {
			Settings.setDeployMode(original)
		}
	}
}
