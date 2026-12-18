package com.danilkinkin.buckwheat.billbreakdown.data

// Stored as String columns (same style as Transaction.category) so RoomConverters
// needs no enum converters.
enum class BillOcrStatus { PENDING, PROCESSING, SUCCEEDED, FAILED, MANUAL }

enum class BillVerificationStatus { UNVERIFIED, NEEDS_REVIEW, VERIFIED }
