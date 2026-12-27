package cz.kamenitxan.jakon.shop.it

import cz.kamenitxan.jakon.shop.payments.TestPaymentGateway
import org.scalatest.DoNotDiscover

import java.net.http.HttpResponse

@DoNotDiscover
class CartPageletTest extends ShopHttpTestBase {

	private val CartCookie = "cart_token"

	private def cartId(browser: Browser): Int = {
		queryInt("SELECT id FROM Cart WHERE token = ?", browser.cookie(CartCookie).get)
	}

	/** Number of the order from redirect to the success page. */
	private def submittedOrderNumber(resp: HttpResponse[String]): String = {
		queryString("SELECT orderNumber FROM ShopOrder WHERE token = ?", location(resp).split("token=")(1))
	}

	private def login(browser: Browser, email: String): Unit = {
		browser.post("/admin", "email" -> email, "password" -> TestPassword)
	}

	/** Fills the cart and selects shipping and payment, so the browser is ready to submit the order. */
	private def prepareCheckout(browser: Browser, gatewayCode: String = "manual"): Unit = {
		val product = createProduct(price = "120", discountPrice = "100")
		assertRedirect(browser.post("/cart/add", "productId" -> product.id.toString, "quantity" -> "2"), "/cart")
		val shipping = createShipping()
		val payment = createPayment(gatewayCode, "10")
		assertRedirect(browser.post("/cart/checkout",
			"shippingMethodId" -> shipping.id.toString, "paymentMethodId" -> payment.id.toString), "/cart/delivery")
	}

	private def deliveryParams(email: String = "buyer@example.com", name: String = "Jan Kupec"): Seq[(String, String)] = Seq(
		"guestEmail" -> email,
		"guestPhone" -> "777888999",
		"billingName" -> name,
		"billingStreet" -> "Hlavní 1",
		"billingCity" -> "Praha",
		"billingZip" -> "11000",
		"billingCountry" -> "CZ",
		"customerNote" -> "Prosím rychle"
	)

	test("empty cart page sets cart cookie") {
		val browser = new Browser
		assertOk(browser.get("/cart"))
		assert(browser.cookie(CartCookie).exists(_.nonEmpty))
		// existing cookie is reused
		val token = browser.cookie(CartCookie)
		assertOk(browser.get("/cart"))
		assert(browser.cookie(CartCookie) == token)
	}

	test("add product, show cart and update quantities") {
		val browser = new Browser
		val product = createProduct(price = "250")

		assertRedirect(browser.post("/cart/add", "productId" -> product.id.toString, "quantity" -> "2"), "/cart")
		val cartPage = browser.get("/cart")
		assertOk(cartPage)
		assert(cartPage.body().contains(product.name))

		// variant is a standalone product, it is added by its own id
		val color = createVariant("Barva")
		val red = createVariantValue(color, "Červená")
		val redVariant = createProductVariant(product, price = "300", values = Seq(red))
		assertRedirect(browser.post("/cart/add", "productId" -> redVariant.id.toString), "/cart")
		val id = cartId(browser)
		assert(queryInt("SELECT COUNT(*) FROM CartItem WHERE cart_id = ?", id) == 2)
		val variantPage = browser.get("/cart")
		assertOk(variantPage)
		assert(variantPage.body().contains("Barva: Červená"))

		val itemId = queryInt("SELECT id FROM CartItem WHERE cart_id = ? AND product_id = ?", id, product.id)
		assertRedirect(browser.post("/cart/update", "itemId" -> itemId.toString, "quantity" -> "4"), "/cart")
		assert(queryInt("SELECT quantity FROM CartItem WHERE id = ?", itemId) == 4)
		assertRedirect(browser.post("/cart/update", "itemId" -> itemId.toString, "quantity" -> "0"), "/cart")
		assert(queryInt("SELECT COUNT(*) FROM CartItem WHERE id = ?", itemId) == 0)
		// invalid values are ignored
		assertRedirect(browser.post("/cart/update", "itemId" -> "abc", "quantity" -> "x"), "/cart")
	}

	test("items in cart of another visitor can't be changed") {
		val owner = new Browser
		owner.post("/cart/add", "productId" -> createProduct().id.toString, "quantity" -> "2")
		val itemId = queryInt("SELECT id FROM CartItem WHERE cart_id = ?", cartId(owner))

		val withoutCart = new Browser
		val withOwnCart = new Browser
		withOwnCart.post("/cart/add", "productId" -> createProduct().id.toString)
		for (browser <- Seq(withoutCart, withOwnCart); quantity <- Seq("9", "0")) {
			assertRedirect(browser.post("/cart/update", "itemId" -> itemId.toString, "quantity" -> quantity), "/cart")
			assert(queryInt("SELECT quantity FROM CartItem WHERE id = ?", itemId) == 2)
		}
	}

	test("product can't be added with invalid quantity") {
		val browser = new Browser
		val product = createProduct()
		for (quantity <- Seq("-10", "0", "x", "")) {
			val resp = browser.post("/cart/add", "productId" -> product.id.toString, "quantity" -> quantity)
			assertRedirect(resp, "/cart")
			// customer ends in the cart
			assertRedirect(browser.get(location(resp)), "/cart")
			assertOk(browser.get("/cart"))
		}
		assert(queryInt("SELECT COUNT(*) FROM CartItem WHERE product_id = ?", product.id) == 0)
	}

	test("negative quantity in query string is refused") {
		val browser = new Browser
		val product = createProduct()
		assertRedirect(browser.post("/cart/add?quantity=-10", "productId" -> product.id.toString), "/cart/add")
		assert(queryInt("SELECT COUNT(*) FROM CartItem WHERE product_id = ?", product.id) == 0)
	}

	test("add to cart without valid product id does nothing") {
		val browser = new Browser
		assertRedirect(browser.post("/cart/add", "productId" -> "not-a-number"), "/cart")
		assertRedirect(browser.post("/cart/add"), "/cart")
		assert(queryInt("SELECT COUNT(*) FROM CartItem WHERE cart_id = ?", cartId(browser)) == 0)
	}

	test("checkout and delivery require items and selected methods") {
		val browser = new Browser
		assertRedirect(browser.get("/cart/checkout"), "/cart")
		assertRedirect(browser.get("/cart/delivery"), "/cart")

		val product = createProduct()
		browser.post("/cart/add", "productId" -> product.id.toString)
		assertOk(browser.get("/cart/checkout"))
		// shipping and payment not selected yet
		assertRedirect(browser.get("/cart/delivery"), "/cart/checkout")
		assertRedirect(browser.post("/cart/checkout", "shippingMethodId" -> "x"), "/cart/checkout")

		val shipping = createShipping()
		val payment = createPayment()
		assertRedirect(browser.post("/cart/checkout",
			"shippingMethodId" -> shipping.id.toString, "paymentMethodId" -> payment.id.toString), "/cart/delivery")
		assertOk(browser.get("/cart/delivery"))
	}

	test("disabled or unknown shipping and payment method can't be selected") {
		val browser = new Browser
		browser.post("/cart/add", "productId" -> createProduct().id.toString)
		val shipping = createShipping()
		val payment = createPayment()
		val disabledShipping = createShipping()
		disabledShipping.enabled = false
		disabledShipping.update()
		val disabledPayment = createPayment()
		disabledPayment.enabled = false
		disabledPayment.update()

		for ((shippingId, paymentId) <- Seq((disabledShipping.id, payment.id), (shipping.id, disabledPayment.id), (999999, payment.id), (shipping.id, 999999))) {
			assertRedirect(browser.post("/cart/checkout",
				"shippingMethodId" -> shippingId.toString, "paymentMethodId" -> paymentId.toString), "/cart/checkout")
			assert(queryInt("SELECT COUNT(*) FROM Cart WHERE id = ? AND selectedShippingMethod_id IS NULL AND selectedPaymentMethod_id IS NULL", cartId(browser)) == 1)
		}
	}

	test("order can't be submitted when selected method was disabled in the meantime") {
		for (disable <- Seq("shipping", "payment")) {
			val browser = new Browser
			browser.post("/cart/add", "productId" -> createProduct().id.toString)
			val shipping = createShipping()
			val payment = createPayment()
			assertRedirect(browser.post("/cart/checkout",
				"shippingMethodId" -> shipping.id.toString, "paymentMethodId" -> payment.id.toString), "/cart/delivery")
			if (disable == "shipping") {
				shipping.enabled = false
				shipping.update()
			} else {
				payment.enabled = false
				payment.update()
			}

			val email = unique("buyer") + "@example.com"
			assertRedirect(browser.get("/cart/delivery"), "/cart/checkout")
			assertRedirect(browser.post("/cart/submit", deliveryParams(email)*), "/cart/checkout")
			assert(queryInt("SELECT COUNT(*) FROM ShopOrder WHERE guestEmail = ?", email) == 0)
			// customer can choose another method
			assertOk(browser.get("/cart/checkout"))
		}
	}

	test("submit order validates cart state and delivery data") {
		val emptyBrowser = new Browser
		assertRedirect(emptyBrowser.post("/cart/submit", deliveryParams()*), "/cart")

		val noMethods = new Browser
		noMethods.post("/cart/add", "productId" -> createProduct().id.toString)
		assertRedirect(noMethods.post("/cart/submit", deliveryParams()*), "/cart/checkout")

		val missingData = new Browser
		prepareCheckout(missingData)
		assertRedirect(missingData.post("/cart/submit", "guestEmail" -> ""), "/cart/delivery")
		assertRedirect(missingData.post("/cart/submit", "guestEmail" -> "a@example.com"), "/cart/delivery")
	}

	test("order of product variant uses variant price and stores readable variant") {
		val browser = new Browser
		val main = createProduct(price = "500")
		val size = createVariant("Velikost")
		val xl = createVariantValue(size, "XL")
		val xlVariant = createProductVariant(main, price = "700", discountPrice = "650", values = Seq(xl))
		assertRedirect(browser.post("/cart/add", "productId" -> xlVariant.id.toString, "quantity" -> "2"), "/cart")
		val shipping = createShipping("0")
		val payment = createPayment()
		browser.post("/cart/checkout", "shippingMethodId" -> shipping.id.toString, "paymentMethodId" -> payment.id.toString)

		val resp = browser.post("/cart/submit", deliveryParams()*)
		val orderNumber = submittedOrderNumber(resp)
		val orderId = queryInt("SELECT id FROM ShopOrder WHERE orderNumber = ?", orderNumber)
		assert(queryInt("SELECT product_id FROM ShopOrderItem WHERE order_id = ?", orderId) == xlVariant.id)
		assert(new java.math.BigDecimal(queryString("SELECT unitPrice FROM ShopOrderItem WHERE order_id = ?", orderId)).compareTo(new java.math.BigDecimal("650")) == 0)
		assert(queryString("SELECT variantSelection FROM ShopOrderItem WHERE order_id = ?", orderId) == "Velikost: XL")
		assert(new java.math.BigDecimal(queryString("SELECT totalPrice FROM ShopOrder WHERE id = ?", orderId)).compareTo(new java.math.BigDecimal("1300")) == 0)
	}

	test("submit order with manual payment creates order, items and email") {
		val browser = new Browser
		prepareCheckout(browser)
		val email = unique("buyer") + "@example.com"
		val resp = browser.post("/cart/submit", deliveryParams(email)*)
		assertRedirect(resp, "/cart/success?token=")

		val orderNumber = submittedOrderNumber(resp)
		val orderId = queryInt("SELECT id FROM ShopOrder WHERE orderNumber = ?", orderNumber)
		assert(orderId > 0)
		assert(queryString("SELECT guestEmail FROM ShopOrder WHERE id = ?", orderId) == email)
		// delivery address falls back to billing address
		assert(queryString("SELECT deliveryCity FROM ShopOrder WHERE id = ?", orderId) == "Praha")
		assert(queryInt("SELECT COUNT(*) FROM ShopOrderItem WHERE order_id = ?", orderId) == 1)
		// 2 x 100 (discount) + 79 shipping + 10 payment
		assert(new java.math.BigDecimal(queryString("SELECT totalPrice FROM ShopOrder WHERE id = ?", orderId)).compareTo(new java.math.BigDecimal("289")) == 0)
		assert(queryInt("SELECT COUNT(*) FROM EmailEntity WHERE addressTo = ?", email) == 1)
		// cart is deleted
		assert(queryInt("SELECT COUNT(*) FROM Cart WHERE token = ?", browser.cookie(CartCookie).getOrElse("")) == 0)

		val success = browser.get(location(resp))
		assertOk(success)
		assert(success.body().contains(orderNumber))
		assert(success.body().contains("/order/status?" + location(resp).split("\\?")(1)))
	}

	test("submit order with redirect gateway redirects to payment page") {
		val browser = new Browser
		prepareCheckout(browser, TestPaymentGateway.Code)
		val resp = browser.post("/cart/submit", deliveryParams()*)
		assertRedirect(resp, TestPaymentGateway.RedirectBase)
	}

	test("submit order as logged in customer links the order to customer") {
		val customer = createCustomer()
		val browser = new Browser
		login(browser, customer.email)
		prepareCheckout(browser)
		val delivery = browser.get("/cart/delivery")
		assertOk(delivery)
		assert(delivery.body().contains(customer.email))
		// customer specific data are prefilled too
		assert(delivery.body().contains(customer.phone))
		assert(delivery.body().contains(customer.city))

		val resp = browser.post("/cart/submit", deliveryParams(customer.email)*)
		val orderNumber = submittedOrderNumber(resp)
		assert(queryInt("SELECT customer_id FROM ShopOrder WHERE orderNumber = ?", orderNumber) == customer.id)
	}

	test("delivery form is prefilled for logged in non-customer user") {
		val user = createPlainUser()
		val browser = new Browser
		login(browser, user.email)
		prepareCheckout(browser)
		val delivery = browser.get("/cart/delivery")
		assertOk(delivery)
		assert(delivery.body().contains(user.email))
	}

	test("success page doesn't reveal order token for order number") {
		val order = createOrder()
		val success = new Browser().get(s"/cart/success?orderNumber=${order.orderNumber}")
		assertOk(success)
		assert(!success.body().contains(order.token))
		assert(!success.body().contains("/order/status"))
	}

	test("success page without or with unknown token") {
		val browser = new Browser
		assertOk(browser.get("/cart/success"))
		val unknown = browser.get("/cart/success?token=UNKNOWN")
		assertOk(unknown)
		assert(!unknown.body().contains("UNKNOWN"))
	}
}
