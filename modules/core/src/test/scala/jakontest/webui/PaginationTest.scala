package jakontest.webui

import cz.kamenitxan.jakon.webui.util.Pagination
import cz.kamenitxan.jakon.webui.util.Pagination.Gap
import org.scalatest.DoNotDiscover
import org.scalatest.funsuite.AnyFunSuite

@DoNotDiscover
class PaginationTest extends AnyFunSuite {

	private def pages(current: Int, pageCount: Int) = Pagination.pages(current, pageCount, radius = 2)

	test("single page") {
		assert(pages(1, 1) == Seq(1))
		assert(pages(1, 0) == Seq(1))
	}

	test("few pages are all shown") {
		assert(pages(1, 5) == Seq(1, 2, 3, 4, 5))
		assert(pages(4, 7) == Seq(1, 2, 3, 4, 5, 6, 7))
	}

	test("pages far from current are hidden") {
		assert(pages(50, 100) == Seq(1, Gap, 48, 49, 50, 51, 52, Gap, 100))
	}

	test("current page near start or end") {
		assert(pages(1, 100) == Seq(1, 2, 3, Gap, 100))
		assert(pages(100, 100) == Seq(1, Gap, 98, 99, 100))
	}

	test("single hidden page is shown instead of gap") {
		assert(pages(5, 100) == Seq(1, 2, 3, 4, 5, 6, 7, Gap, 100))
		assert(pages(96, 100) == Seq(1, Gap, 94, 95, 96, 97, 98, 99, 100))
	}

	test("current page out of range is clamped") {
		assert(pages(500, 100) == Seq(1, Gap, 98, 99, 100))
		assert(pages(-3, 100) == Seq(1, 2, 3, Gap, 100))
	}

	test("default radius shows 5 pages on each side") {
		assert(Pagination.pages(50, 100) == Seq(1, Gap) ++ (45 to 55) ++ Seq(Gap, 100))
	}

	test("java list for templates") {
		assert(Pagination.pagesJava(7, 30).toString == "[1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 0, 30]")
	}
}
