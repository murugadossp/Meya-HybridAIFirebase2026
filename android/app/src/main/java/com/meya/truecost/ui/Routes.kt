package com.meya.truecost.ui

object Routes {
    const val WELCOME = "welcome"
    const val HOME = "home"
    const val TRUECOST_HOME = "truecost/home"
    const val TRUECOST_SCAN = "truecost/scan"
    const val TRUECOST_READING = "truecost/reading"
    const val TRUECOST_CONFIRM = "truecost/confirm?scanId={scanId}"
    const val TRUECOST_REVEAL = "truecost/reveal?scanId={scanId}"
    const val TRUECOST_NEEDS_INPUT = "truecost/needs_input?scanId={scanId}"
    const val TRUECOST_EVIDENCE = "truecost/evidence?scanId={scanId}"
    const val TRUECOST_FALLBACK = "truecost/fallback"
    const val AUDIT_CHOOSE_PDF = "audit/choose_pdf"
    const val CLOUD_CONSENT = "cloud/consent"
    const val AUDIT_RESULTS = "audit/results"
    const val SUBSCRIPTIONS = "subscriptions"
    const val SUBSCRIPTION_DETAIL = "subscriptions/{id}"
    const val ADD_EXPENSE = "activity/add"
    const val ACTIVITY = "activity"
    const val INSIGHTS = "activity/insights"
    const val SETTINGS = "settings"

    fun truecostConfirm(scanId: String) = "truecost/confirm?scanId=$scanId"
    fun truecostReveal(scanId: String) = "truecost/reveal?scanId=$scanId"
    fun truecostNeedsInput(scanId: String) = "truecost/needs_input?scanId=$scanId"
    fun truecostEvidence(scanId: String) = "truecost/evidence?scanId=$scanId"
    fun subscriptionDetail(id: String) = "subscriptions/$id"
}
