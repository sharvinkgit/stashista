package com.stashista.feature.cart

/** Does nothing; for screenshots and tests that only look at a state. */
internal object SilentActions : CartActions, OrdersActions {
    override fun retry() = Unit
    override fun open(url: String) = Unit
    override fun problemShown() = Unit
    override fun markOrdered(ids: Set<Long>) = Unit
    override fun removeFromCart(id: Long) = Unit
}
