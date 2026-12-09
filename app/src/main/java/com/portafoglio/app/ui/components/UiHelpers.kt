package com.portafoglio.app.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.ui.graphics.vector.ImageVector
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.*

fun formatEuro(cents: Long, showPlusSign: Boolean = false): String {
    val format = NumberFormat.getCurrencyInstance(Locale.ITALY)
    val value = cents / 100.0
    val formatted = format.format(value)
    return if (showPlusSign && cents > 0) "+$formatted" else formatted
}

fun formatDateHeader(timestamp: Long): String {
    val cal = Calendar.getInstance()
    val todayCal = Calendar.getInstance()
    cal.timeInMillis = timestamp

    val sameYear = cal.get(Calendar.YEAR) == todayCal.get(Calendar.YEAR)
    val dayDiff = todayCal.get(Calendar.DAY_OF_YEAR) - cal.get(Calendar.DAY_OF_YEAR)
    return when {
        sameYear && dayDiff == 0 -> "Oggi"
        sameYear && dayDiff == 1 -> "Ieri"
        else -> SimpleDateFormat("dd MMM yyyy", Locale.ITALIAN).format(Date(timestamp))
    }
}

fun formatShortDate(timestamp: Long): String {
    return SimpleDateFormat("dd MMM", Locale.ITALIAN).format(Date(timestamp))
}

fun formatTime(timestamp: Long): String {
    return SimpleDateFormat("HH:mm", Locale.ITALIAN).format(Date(timestamp))
}

fun iconForName(name: String): ImageVector {
    return when (name) {
        "wallet" -> Icons.Rounded.AccountBalanceWallet
        "account_balance" -> Icons.Rounded.AccountBalance
        "credit_card" -> Icons.Rounded.CreditCard
        "savings" -> Icons.Rounded.Savings
        "restaurant" -> Icons.Rounded.Restaurant
        "shopping_cart" -> Icons.Rounded.ShoppingCart
        "shopping_bag" -> Icons.Rounded.ShoppingBag
        "home" -> Icons.Rounded.Home
        "directions_car" -> Icons.Rounded.DirectionsCar
        "movie" -> Icons.Rounded.Movie
        "medical_services" -> Icons.Rounded.MedicalServices
        "subscriptions" -> Icons.Rounded.Subscriptions
        "flight" -> Icons.Rounded.Flight
        "work" -> Icons.Rounded.Work
        "trending_up" -> Icons.Rounded.TrendingUp
        "card_giftcard" -> Icons.Rounded.CardGiftcard
        else -> Icons.Rounded.Category
    }
}
