package cz.kamenitxan.jakon.webui.controller.impl

import cz.kamenitxan.jakon.core.database.DBHelper
import cz.kamenitxan.jakon.core.model.JakonUser
import cz.kamenitxan.jakon.core.service.UserService
import cz.kamenitxan.jakon.utils.security.AuthUtils
import cz.kamenitxan.jakon.utils.{PageContext, Utils}
import cz.kamenitxan.jakon.webui.ModelAndView
import cz.kamenitxan.jakon.webui.conform.FieldConformer
import cz.kamenitxan.jakon.webui.conform.FieldConformer.*
import io.javalin.http.Context

import java.lang.reflect.Field
import scala.jdk.CollectionConverters.*
import scala.language.postfixOps

/**
  * Created by TPa on 01.05.18.
  */
object UserController {

	/**
	  * Fields a user may change on its own profile. Everything else (acl, enabled, emailConfirmed, ...) is neither
	  * shown nor saved, a new field of the user has to be allowed here explicitly.
	  */
	private val EditableFields = Set("username", "email", "firstName", "lastName", "password", "locale")

	def render(ctx: Context): ModelAndView = {
		if (PageContext.getInstance().getLoggedUser.isEmpty) {
			return new cz.kamenitxan.jakon.webui.Context(Map[String, Any](
				"objectName" -> classOf[JakonUser].getSimpleName
			), "pages/unauthorized")
		}
		val user = PageContext.getInstance().getLoggedUser.get
		val f = FieldConformer.getFieldInfos(user, getEditableFields(user)).asJava
		new cz.kamenitxan.jakon.webui.Context(Map[String, Any](
			"objectName" -> classOf[JakonUser].getSimpleName,
			"object" -> user,
			"id" -> user.id,
			"fields" -> f), "pages/profile")
	}

	def update(ctx: Context): ModelAndView = {
		if (PageContext.getInstance().getLoggedUser.isEmpty) {
			return new cz.kamenitxan.jakon.webui.Context(Map[String, Any](
				"objectName" -> classOf[JakonUser].getSimpleName
			), "pages/unauthorized")
		}
		val userId = PageContext.getInstance().getLoggedUser.get.id
		// the user in session may be outdated, saving it would e.g. restore a role removed by an administrator
		val user = DBHelper.withDbConnection(implicit conn => UserService.getById(userId))

		for (field <- getEditableFields(user) if field.getName != "password") {
			val value = Option(ctx.formParam(field.getName)).map(_.conform(field)).orNull
			if (value != null) {
				field.setAccessible(true)
				field.set(user, value)
			}
		}
		// the profile form sends the stored hash back when the password is not changed
		Option(ctx.formParam("password"))
			.filter(p => p.nonEmpty && !AuthUtils.isPasswordHash(p))
			.foreach(p => user.password = p)

		DBHelper.withDbConnection(implicit conn => UserService.updateUser(user, ctx))
		ctx.sessionAttribute("user", user)
		ctx.redirect("/admin/profile")
		new cz.kamenitxan.jakon.webui.Context(Map[String, Any](), "pages/profile")
	}

	private def getEditableFields(user: JakonUser): Seq[Field] = {
		Utils.getFieldsUpTo(user.getClass, classOf[Object]).filter(f => EditableFields.contains(f.getName))
	}
}
