package cz.kamenitxan.jakon.webui.util

import scala.jdk.CollectionConverters.*

/** Page links shown in admin pagination (includes/pagination.peb). */
object Pagination {

	/** Marks hidden pages, rendered as "…". */
	val Gap: Int = 0

	/**
	  * Pages to show: the first and last page, and `radius` pages around the current page.
	  * The other pages are replaced by [[Gap]], except a single hidden page, which is shown instead of the gap.
	  *
	  * e.g. current 50 of 100 pages: 1, …, 45, 46, …, 54, 55, …, 100
	  */
	def pages(current: Int, pageCount: Int, radius: Int = 5): Seq[Int] = {
		val count = Math.max(pageCount, 1)
		val page = Math.min(Math.max(current, 1), count)
		val shown = (Seq(1, count) ++ (page - radius to page + radius)).filter(p => p >= 1 && p <= count).distinct.sorted
		shown.zip(shown.tail :+ shown.last).flatMap { case (p, next) =>
			next - p match {
				case 2 => Seq(p, p + 1)
				case d if d > 2 => Seq(p, Gap)
				case _ => Seq(p)
			}
		}
	}

	/** [[pages]] as a java list for templates. */
	def pagesJava(current: Int, pageCount: Int): java.util.List[Integer] = pages(current, pageCount).map(Integer.valueOf).asJava
}
