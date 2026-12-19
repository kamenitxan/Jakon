package cz.kamenitxan.jakon.core.service

import cz.kamenitxan.jakon.core.configuration.Settings
import cz.kamenitxan.jakon.core.database.DBHelper
import cz.kamenitxan.jakon.core.model.JakonUser
import cz.kamenitxan.jakon.utils.Utils.StringImprovements
import cz.kamenitxan.jakon.utils.mail.{EmailEntity, EmailSendTask}
import cz.kamenitxan.jakon.logging.Logger
import cz.kamenitxan.jakon.utils.security.{AesEncryptor, AuthUtils}
import cz.kamenitxan.jakon.webui.entity.ResetPasswordEmailEntity
import io.javalin.http.Context

import java.security.SecureRandom
import java.sql.Connection
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.{Calendar, Date}
import scala.util.Random

object UserService {
	implicit val cls: Class[JakonUser] = classOf[JakonUser]

	/** Name of the email template sent after the password of a user was changed. */
	val PasswordChangedTemplate = "PASSWORD_CHANGED"
	private val ChangedAtFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm z")

	private val SecretLength = 32
	private val secureRandom = new Random(new SecureRandom())

	private def generateSecret(): String = secureRandom.alphanumeric.take(SecretLength).mkString

	// language=SQL
	val SQL_FIND_USER = "SELECT * FROM JakonUser WHERE email = ?"
	// language=SQL
	val SQL_FIND_USER_BY_USERNAME = "SELECT * FROM JakonUser WHERE username = ?"
	
	def getById(id: Int)(implicit conn: Connection): JakonUser = {
		val stmt = conn.prepareStatement("SELECT * FROM JakonUser WHERE id = ?")
		stmt.setInt(1, id)
		DBHelper.selectSingleDeep(stmt)
	}

	def getByEmail(email: String)(implicit conn: Connection): JakonUser = {
		val stmt = conn.prepareStatement(SQL_FIND_USER)
		stmt.setString(1, email)
		DBHelper.selectSingleDeep(stmt)
	}

	def getByUsername(username: String)(implicit conn: Connection): JakonUser = {
		val stmt = conn.prepareStatement(SQL_FIND_USER_BY_USERNAME)
		stmt.setString(1, username)
		DBHelper.selectSingleDeep(stmt)
	}

	def getAllUsers()(implicit conn: Connection): Seq[JakonUser] = {
		val sql = "SELECT * FROM JakonUser JOIN AclRule AR ON JakonUser.acl_id = AR.id ORDER BY AR.id;"
		val stmt = conn.createStatement()
		DBHelper.selectDeep(stmt, sql)
	}

	def getMasterAdmin()(implicit conn: Connection): JakonUser = {
		val sql = "SELECT * FROM JakonUser JOIN AclRule AR ON JakonUser.acl_id = AR.id WHERE AR.masterAdmin = 1 ORDER BY AR.id LIMIT 1;"
		val stmt = conn.createStatement()
		DBHelper.selectSingleDeep(stmt, sql) match {
			case Some(value) => value
			case None => throw new IllegalStateException("No master admin found")
		}
	}

	/**
	  * Sends FORGET_PASSWORD email to user
	  *
	  * @param user     jakonUser
	  * @param ctx      context
	  * @param expireIn expiration time in hours
	  * @param conn     DB connection
	  * @return true if successful
	  */
	def sendForgetPasswordEmail(user: JakonUser, ctx: Context, expireIn: Int = 1)(implicit conn: Connection): Boolean = {
		if (!Settings.isEmailEnabled) return false

		val tmpl = EmailTemplateService.getByName("FORGET_PASSWORD")

		val resetEmailEntity = new ResetPasswordEmailEntity()
		resetEmailEntity.user = user
		resetEmailEntity.secret = generateSecret()
		resetEmailEntity.token = AesEncryptor.encrypt(resetEmailEntity.secret).urlEncode
		resetEmailEntity.expirationDate = {
			val cal: Calendar = Calendar.getInstance
			cal.setTime(new Date)
			cal.add(Calendar.HOUR, expireIn)
			cal.getTime
		}
		resetEmailEntity.create()

		val email = new EmailEntity("FORGET_PASSWORD", user.email, tmpl.subject, Map[String, String](
			"firstName" -> user.firstName,
			"lastName" -> user.lastName,
			"email" -> user.email,
			"username" -> user.username,
			"token" -> resetEmailEntity.token,
			"protocol" -> (if (ctx.req().isSecure) "https" else "http"),
			"host" -> ctx.host(),
			EmailSendTask.TMPL_LANG -> Settings.getDefaultLocale.getCountry

		))
		email.create()
		true
	}

	/**
	  * Updates the user and, when its password was changed, notifies the user by email.
	  * The notification goes to the email address stored before the update, so that the owner of the account
	  * learns about the change even when the email was changed at the same time.
	  *
	  * Must not be called with an open write transaction on conn: user.update() and the email use their own
	  * DB connections, which would be blocked by it on SQLite.
	  *
	  * @param user jakonUser with the new values set, a new password in plain text
	  * @param ctx  context of the request that changed the user
	  * @param conn DB connection
	  */
	def updateUser(user: JakonUser, ctx: Context)(implicit conn: Connection): Unit = {
		// an unchanged password is the stored bcrypt hash, a new one is plain text until update() hashes it
		val passwordChanged = !AuthUtils.isPasswordHash(user.password)
		val previousEmail = if (passwordChanged) getStoredEmail(user.id) else None
		user.update()
		if (passwordChanged) {
			try {
				sendPasswordChangedEmail(user, previousEmail.getOrElse(user.email), ctx)
			} catch {
				// the password is already changed, a failed notification must not fail the request
				case e: Exception => Logger.error(s"Failed to create password changed email for $user", e)
			}
		}
	}

	private def getStoredEmail(userId: Int)(implicit conn: Connection): Option[String] = {
		val stmt = conn.prepareStatement("SELECT email FROM JakonUser WHERE id = ?")
		try {
			stmt.setInt(1, userId)
			val rs = stmt.executeQuery()
			if (rs.next()) Option(rs.getString(1)) else None
		} finally {
			stmt.close()
		}
	}

	/**
	  * Sends PASSWORD_CHANGED email to user
	  *
	  * @param user jakonUser whose password was changed
	  * @param to   address to send the email to
	  * @param ctx  context
	  * @param conn DB connection
	  * @return true if the email was created
	  */
	def sendPasswordChangedEmail(user: JakonUser, to: String, ctx: Context)(implicit conn: Connection): Boolean = {
		if (!Settings.isEmailEnabled) return false

		val tmpl = EmailTemplateService.getByName(PasswordChangedTemplate)
		if (tmpl == null) {
			Logger.warn(s"Email template $PasswordChangedTemplate not found, password change of $user is not notified")
			return false
		}

		val email = new EmailEntity(PasswordChangedTemplate, to, tmpl.subject, Map[String, String](
			"firstName" -> user.firstName,
			"lastName" -> user.lastName,
			"email" -> user.email,
			"username" -> user.username,
			"changedAt" -> ZonedDateTime.now().format(ChangedAtFormat),
			"protocol" -> (if (ctx.req().isSecure) "https" else "http"),
			"host" -> ctx.host(),
			EmailSendTask.TMPL_LANG -> Settings.getDefaultLocale.getCountry
		))
		email.create()
		true
	}
}
