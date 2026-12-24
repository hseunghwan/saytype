package com.saytype.android.bubble

import android.text.InputType

data class FieldTraits(
    val packageName: String,
    val inputType: Int,
    val password: Boolean,
    val dataSensitive: Boolean,
    val noPersonalizedLearning: Boolean,
) {
    val acceptsDictation: Boolean
        get() = !password && !dataSensitive && !noPersonalizedLearning &&
            !isPasswordInput(inputType) && packageName !in FinanceApps.packages
}

private fun isPasswordInput(inputType: Int): Boolean {
    val variation = inputType and InputType.TYPE_MASK_VARIATION
    return when (inputType and InputType.TYPE_MASK_CLASS) {
        InputType.TYPE_CLASS_TEXT ->
            variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
        InputType.TYPE_CLASS_NUMBER -> variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
        else -> false
    }
}

object FinanceApps {
    private val names = mapOf(
        "com.kbstar.kbbank" to "KB Star Banking",
        "com.shinhan.sbanking" to "Shinhan Super SOL",
        "com.wooribank.smart.npib" to "Woori WON Banking",
        "com.hanabank.oqf" to "Hana One Q",
        "com.kebhana.hanapush" to "Hana One Q (previous app)",
        "com.ibk.android.ionebank" to "IBK i-ONE Bank",
        "nh.smart.banking" to "NH Smart Banking",
        "com.nonghyup.nhallonebank" to "NH All One Bank",
        "com.kakaobank.channel" to "KakaoBank",
        "com.kbankwith.smartbank" to "K bank",
        "viva.republica.toss" to "Toss",
        "com.kakaopay.app" to "Kakao Pay",
        "com.naverfin.payapp" to "Naver Pay",
        "com.nhnent.payapp" to "PAYCO",
        "com.samsung.android.spay" to "Samsung Wallet",
        "com.shcard.smartpay" to "Shinhan SOL Pay",
        "com.kbcard.cxh.appcard" to "KB Pay",
        "com.hyundaicard.appcard" to "Hyundai Card",
        "com.hanaskcard.paycla" to "Hana Pay",
        "com.lcacApp" to "Digi LOCA (Lotte Card)",
        "net.ib.android.smcard" to "Monimo (Samsung Card)",
        "com.google.android.apps.walletnfcrel" to "Google Wallet",
        "com.google.android.apps.nbu.paisa.user" to "Google Pay (India)",
        "com.paypal.android.p2pmobile" to "PayPal",
        "com.venmo" to "Venmo",
        "com.squareup.cash" to "Cash App",
        "com.chase.sig.android" to "Chase",
        "com.infonow.bofa" to "Bank of America",
        "com.wf.wellsfargomobile" to "Wells Fargo",
        "com.citi.citimobile" to "Citi",
        "com.konylabs.capitalone" to "Capital One",
        "com.starfinanz.smob.android.sfinanzstatus" to "Sparkasse",
        "com.transferwise.android" to "Wise",
        "com.revolut.revolut" to "Revolut",
        "com.eg.android.AlipayGphone" to "Alipay",
        "net.one97.paytm" to "Paytm",
        "com.phonepe.app" to "PhonePe",
    )

    val packages: Set<String> = names.keys
}
