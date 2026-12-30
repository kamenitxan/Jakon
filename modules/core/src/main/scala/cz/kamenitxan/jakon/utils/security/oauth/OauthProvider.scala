package cz.kamenitxan.jakon.utils.security.oauth

import cz.kamenitxan.jakon.core.configuration.Settings
import cz.kamenitxan.jakon.core.service.UserService
import cz.kamenitxan.jakon.logging.Logger
import cz.kamenitxan.jakon.utils.PageContext
import cz.kamenitxan.jakon.utils.security.AuthUtils
import cz.kamenitxan.jakon.webui.entity.{Message, MessageSeverity}
import io.javalin.http.Context

import java.sql.Connection
import scala.util.Random

trait OauthProvider {

	val isEnabled: Boolean

	def authInfo(ctx: Context, redirectTo : String = null): OauthInfo

	def handleAuthResponse(ctx: Context)(implicit conn: Connection): Boolean

	def logIn(ctx: Context, email: String)(implicit conn: Connection): Boolean = {
		val user = UserService.getByEmail(email)
		if (user == null) {
			PageContext.getInstance().messages += new Message(MessageSeverity.ERROR, "WRONG_EMAIL_OR_PASSWORD")
			false
		} else if (!user.enabled) {
			Logger.info("User " + user.username + " is not enabled")
			PageContext.getInstance().messages += new Message(MessageSeverity.ERROR, "USER_NOT_ENABLED")
			false
		} else {
			Logger.info("User " + user.username + " logged in")
			AuthUtils.logIn(ctx, user)
			true
		}
	}

	/** Address the provider redirects back to, handled by [[OauthLoginRouter]]. Must match the one registered at the provider.
	 * Providers are used only behind HTTPS proxy, so the port of the application is not part of it. */
	protected def callbackUrl: String = s"https://${Settings.getHostname}/admin/login/oauth?provider=${this.getClass.getSimpleName}"

	protected def getSecretState(ctx: Context): String = {
		val secretState = this.getClass.getSimpleName + new Random().nextInt(99999)
		secretState
	}
}

object OauthProvider {
	final val REDIRECT_TO = "redirectTo"

}
