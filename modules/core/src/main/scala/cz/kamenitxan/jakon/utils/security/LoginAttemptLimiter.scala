package cz.kamenitxan.jakon.utils.security

import java.util.Locale
import scala.collection.mutable

/**
 * Limits unsuccessful login attempts from one IP address, separately for each account and in total.
 * Attempts to one account are never limited for all addresses, otherwise anybody could lock the account of its owner.
 *
 * Attempts are counted in a fixed window beginning with the first one and refused attempts are not counted,
 * so the lock can't be prolonged.
 *
 * @param now current time in milliseconds
 */
class LoginAttemptLimiter(now: () => Long = () => System.currentTimeMillis()) {

	import LoginAttemptLimiter.*

	private case class Key(ip: String, account: Option[String])

	private case class Attempts(count: Int, windowStart: Long)

	private val attempts = mutable.Map[Key, Attempts]()

	/**
	 * Counts the attempt before the password is checked, so parallel requests can't get over the limit.
	 * [[succeeded]] must be called after successful login.
	 *
	 * @return false if the limit is reached and the password must not be checked
	 */
	def tryAttempt(email: String, ip: String): Boolean = synchronized {
		val time = now()
		attempts.filterInPlace((_, a) => time - a.windowStart < WindowMillis)

		val limits = Seq(accountKey(email, ip) -> MaxAttemptsPerAccount, Key(ip, None) -> MaxAttemptsPerIp)
		if (limits.exists((key, max) => attempts.get(key).exists(_.count >= max))) {
			false
		} else {
			limits.foreach((key, _) => {
				val current = attempts.getOrElse(key, Attempts(0, time))
				attempts.put(key, current.copy(count = current.count + 1))
			})
			true
		}
	}

	/** Forgets attempts to the account. Failed attempts to other accounts from the same address are still counted. */
	def succeeded(email: String, ip: String): Unit = synchronized {
		attempts.remove(accountKey(email, ip))
		attempts.updateWith(Key(ip, None))(_.map(a => a.copy(count = a.count - 1)).filter(_.count > 0))
	}

	private def accountKey(email: String, ip: String): Key = Key(ip, Some(email.trim.toLowerCase(Locale.ROOT).take(255)))
}

object LoginAttemptLimiter extends LoginAttemptLimiter(() => System.currentTimeMillis()) {
	val MaxAttemptsPerAccount = 5
	val MaxAttemptsPerIp = 20
	val WindowMillis: Long = 10 * 60 * 1000
}
