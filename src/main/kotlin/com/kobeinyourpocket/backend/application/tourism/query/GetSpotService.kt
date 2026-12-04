package com.kobeinyourpocket.backend.application.tourism.query

import com.kobeinyourpocket.backend.application.tourism.SpotNotFoundException
import com.kobeinyourpocket.backend.domain.common.localization.Language
import com.kobeinyourpocket.backend.domain.tourism.spot.vo.SpotId
import org.springframework.stereotype.Service

/**
 * 詳細取得ユースケース（read）。存在しなければ [SpotNotFoundException]。
 *
 * 閲覧数（#256）は一覧と同じクエリで [SpotView.viewCount] に載ってくる（#263）。一覧と詳細で同じ値になる。
 */
@Service
class GetSpotService(
    private val spotQuery: SpotQuery,
) {
    fun getSpot(
        id: SpotId,
        language: Language,
    ): SpotView = spotQuery.findByIdResolved(id, language) ?: throw SpotNotFoundException(id)
}
