package com.kobeinyourpocket.backend.application.tourism.query

import com.kobeinyourpocket.backend.domain.common.localization.Language

/**
 * read 専用 port。application が定義し infrastructure.query が実装する（#239）。
 *
 * 集計は閲覧の合計（全期間）。日別などの集計が必要になったら、ここに足す。
 * スポット一覧・詳細の閲覧数は [SpotQuery] が同じクエリの中で数える（#263）。
 */
interface SpotViewCountQuery {
    /**
     * スポット別の閲覧数を、多い順に返す（同数は spot_id 順）。運営向けの閲覧数一覧（#241）で使う。
     * スポット名は [language] → 既定言語 → spot_id の順で解決する。
     * 閲覧が 1 件も無いスポットと、削除済みのスポットは含めない。
     */
    fun countAllBySpot(language: Language): List<SpotViewCount>
}
