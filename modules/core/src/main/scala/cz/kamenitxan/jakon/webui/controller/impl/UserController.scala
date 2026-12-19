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

	private val excludedFields = ObjectController.excludedFields ++ Seq("acl")

	def render(ctx: Context): ModelAndView = {
		if (PageContext.getInstance().getLoggedUser.isEmpty) {
			return new cz.kamenitxan.jakon.webui.Context(Map[String, Any](
				"objectName" -> classOf[JakonUser].getSimpleName
			), "pages/unauthorized")
		}
		val user = PageContext.getInstance().getLoggedUser.get
		val fields = Utils.getFieldsUpTo(user.getClass, classOf[Object]).filter(n => !excludedFields.contains(n.getName))
		val f = FieldConformer.getFieldInfos(user, fields).asJava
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
		val params = ctx.formParamMap().asScala
		val user = PageContext.getInstance().getLoggedUser.get
		val userFields = Utils.getFieldsUpTo(user.getClass, classOf[Object])
		
		for (p <- params.filter(p => !p._1.equals("id"))) {
			val fieldRefOpt = userFields.find(f => f.getName.equals(p._1))
			if (fieldRefOpt.isDefined) {
				val fieldRef = fieldRefOpt.get
				fieldRef.setAccessible(true)
				val newValue = p._2.asScala.head.conform(fieldRef)
				setValue(user, fieldRef, p._1, newValue)
			}
		}

		DBHelper.withDbConnection(implicit conn => UserService.updateUser(user, ctx))
		ctx.redirect("/admin/profile")
		new cz.kamenitxan.jakon.webui.Context(Map[String, Any](), "pages/profile")
	}

	private def setValue(user: JakonUser, fieldRef: Field, paramName: String,  value: Any): Unit = {
		if (value != null) {
			if (paramName.equals("password")) {
				// the profile form sends the stored hash back when the password is not changed
				if (!AuthUtils.isPasswordHash(value.asInstanceOf[String])) {
					fieldRef.set(user, value)
				}
			} else {
				fieldRef.set(user, value)
			}
		}
	}
}
