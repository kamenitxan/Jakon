package cz.kamenitxan.jakon.utils.security

import io.javalin.http.Context

import java.net.{Inet6Address, InetAddress}

object ClientIp {

	/**
	 * IP address of the client. X-Forwarded-For is always trusted, proxy must remove the one sent by the client.
	 * IPv6 address is reduced to its /64 network, because one client usually has the whole network.
	 */
	def get(ctx: Context): String = {
		val ip = Option(ctx.header("X-Forwarded-For")).map(_.split(",").head.trim).getOrElse(ctx.ip())
		if (ip.contains(":")) {
			InetAddress.getByName(ip) match {
				case v6: Inet6Address => InetAddress.getByAddress(v6.getAddress.take(8).padTo(16, 0.toByte)).getHostAddress
				case v4 => v4.getHostAddress
			}
		} else {
			ip
		}
	}
}
