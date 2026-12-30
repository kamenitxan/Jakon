package jakontest.utils

import cz.kamenitxan.jakon.core.database.DBHelper
import cz.kamenitxan.jakon.core.model.JakonUser
import cz.kamenitxan.jakon.core.service.AclRuleService
import cz.kamenitxan.jakon.utils.PageContext
import cz.kamenitxan.jakon.utils.security.AesEncryptor
import cz.kamenitxan.jakon.utils.security.oauth.Google.createAuthUrl
import cz.kamenitxan.jakon.utils.security.oauth.{OauthInfo, OauthProvider}
import cz.kamenitxan.jakon.webui.entity.{Message, MessageSeverity}
import io.javalin.http.Context
import jakontest.test.TestBase
import org.scalamock.scalatest.MockFactory
import org.scalatest.DoNotDiscover

import java.sql.Connection

@DoNotDiscover
class SecurityTest extends TestBase with MockFactory {

	val fakeReq: Context = ScalalinServletContext()


	class TestOauthProvider(email: String) extends OauthProvider  {
		override val isEnabled: Boolean = true

		override def authInfo(ctx: Context, redirectTo: String): OauthInfo = OauthInfo("test", createAuthUrl(ctx, redirectTo))

		override def handleAuthResponse(ctx: Context)(implicit conn: Connection): Boolean = {
			logIn(ctx, email)
		}

		def callback: String = callbackUrl
	}

	test("encrypt&decrypt") { _ =>
		val toenc = "slaninaabucek534534345354345345345345432543254432543254325"
		val enc = AesEncryptor.encrypt(toenc)
		val dec = AesEncryptor.decrypt(enc)
		assert(toenc == dec)
	}

	test("OauthProvider") { _ =>
	    assert("redirectTo" == OauthProvider.REDIRECT_TO)
	}

	test("Google") { f =>
		implicit val driver = f.driver
		f.driver.get(adminHost + "login/oauth?provider=Google$")
		checkPageLoad(".card-title")
	}

	test("test provider bob") { _ =>
		PageContext.init(fakeReq)
		PageContext.getInstance().messages += new Message(MessageSeverity.ERROR, "")
		val provider = new TestOauthProvider("bob@test.test")
		provider.authInfo(fakeReq, "")
		provider.handleAuthResponse(fakeReq)(DBHelper.getConnection)
		PageContext.destroy()
	}

	test("test provider admin") { _ =>
		PageContext.init(fakeReq)
		PageContext.getInstance().messages += new Message(MessageSeverity.ERROR, "")
		val provider = new TestOauthProvider("admin@admin.cz")
		provider.authInfo(fakeReq, "")
		provider.handleAuthResponse(fakeReq)(DBHelper.getConnection)
		PageContext.destroy()
	}

	test("disabled user can not log in through provider") { _ =>
		PageContext.init(fakeReq)
		try {
			DBHelper.withDbConnection(implicit conn => {
				val user = new JakonUser()
				user.username = "oauthDisabled"
				user.email = s"oauth${System.nanoTime()}@test.test"
				user.password = "password"
				user.acl = AclRuleService.getByName("Admin").get
				user.enabled = false
				user.create()

				val provider = new TestOauthProvider(user.email)
				assert(!provider.handleAuthResponse(fakeReq))
				assert(PageContext.getInstance().messages.exists(_.text == "USER_NOT_ENABLED"))

				user.enabled = true
				user.update()
				assert(provider.handleAuthResponse(fakeReq))
			})
		} finally {
			PageContext.destroy()
		}
	}

}
