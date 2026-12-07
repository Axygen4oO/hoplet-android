package com.wdtt.client

private val updateContentRange = Regex("bytes ([0-9]+)-([0-9]+)/([0-9]+)")
private val strongEtagPattern = Regex("\"[!#-~\u0080-\u00ff]*\"")

internal fun strongUpdateEtag(value: String?): String? =
    value?.takeIf(strongEtagPattern::matches)

internal fun validatedUpdateRangeTotal(
    contentRange: String?,
    offset: Long,
    contentLength: Long,
    expectedSize: Long,
    requestedEtag: String,
    responseEtag: String?,
): Long? {
    if (offset <= 0L || strongUpdateEtag(requestedEtag) == null) return null
    if (responseEtag != null && responseEtag != requestedEtag) return null
    val range = updateContentRange.matchEntire(contentRange.orEmpty()) ?: return null
    val first = range.groupValues[1].toLongOrNull() ?: return null
    val last = range.groupValues[2].toLongOrNull() ?: return null
    val total = range.groupValues[3].toLongOrNull() ?: return null
    if (first != offset || total <= offset || last != total - 1L) return null
    if (expectedSize > 0L && total != expectedSize) return null
    if (contentLength >= 0L && contentLength != total - offset) return null
    return total
}
