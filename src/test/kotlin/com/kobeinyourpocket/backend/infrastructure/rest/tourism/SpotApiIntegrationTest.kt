package com.kobeinyourpocket.backend.infrastructure.rest.tourism

import com.jayway.jsonpath.JsonPath
import com.kobeinyourpocket.backend.domain.user.vo.Role
import com.kobeinyourpocket.backend.infrastructure.ratelimit.ClientIps.fromUniqueIp
import com.kobeinyourpocket.backend.infrastructure.security.withRole
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.hasSize
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.MediaType
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.transaction.annotation.Transactional
import kotlin.test.Test

/**
 * 一覧/登録の統合テスト（#27）。controller → application → JPA → DB を実 Bean で通し、
 * `spot` / `spot_localization` への永続化とモック互換レスポンスを end-to-end で検証する。
 *
 * テスト環境は H2（`application-test.yml`、Hibernate create-drop / Flyway 無効）。
 * 各テストは [Transactional] でロールバックし相互に独立させる（§5.1 / #27）。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class SpotApiIntegrationTest {
    @Autowired
    private lateinit var mockMvc: MockMvc

    private val registerBody =
        """
        {
          "genre": "landmark",
          "coordinates": { "latitude": 34.6826, "longitude": 135.1863 },
          "imageUrl": "https://example.com/kobe-port-tower.webp",
          "localizations": {
            "ja": {
              "name": "神戸ポートタワー",
              "categoryLabel": "ランドマーク",
              "description": "神戸のシンボル。",
              "businessHours": "9:00-23:00",
              "address": "神戸市中央区波止場町5-5"
            },
            "en": {
              "name": "Kobe Port Tower",
              "categoryLabel": "Landmark",
              "description": "The symbol of Kobe.",
              "businessHours": "9:00-23:00",
              "address": "5-5 Hatobacho, Chuo-ku, Kobe"
            },
            "zh": {
              "name": "神户港塔",
              "categoryLabel": "地标",
              "description": "神户的象征。",
              "businessHours": "9:00-23:00",
              "address": "神户市中央区波止场町5-5"
            },
            "ko": {
              "name": "고베 포트 타워",
              "categoryLabel": "랜드마크",
              "description": "고베의 상징.",
              "businessHours": "9:00-23:00",
              "address": "고베시 주오구 하토바초 5-5"
            }
          }
        }
        """.trimIndent()

    /** PUT は [registerBody] と同じ形（全項目・4 言語必須の全置換）。genre / 画像 / 名称を変えている。 */
    private val updateBody =
        """
        {
          "genre": "gourmet",
          "coordinates": { "latitude": 34.7000, "longitude": 135.2000 },
          "imageUrl": "https://example.com/renewed.webp",
          "localizations": {
            "ja": {
              "name": "神戸ポートタワー（改）",
              "categoryLabel": "展望",
              "description": "リニューアル後の説明。",
              "businessHours": "10:00-22:00",
              "address": "神戸市中央区波止場町5-5"
            },
            "en": {
              "name": "Kobe Port Tower (renewed)",
              "categoryLabel": "Observation",
              "description": "Description after renewal.",
              "businessHours": "10:00-22:00",
              "address": "5-5 Hatobacho, Chuo-ku, Kobe"
            },
            "zh": {
              "name": "神户港塔（改）",
              "categoryLabel": "观景",
              "description": "翻新后的说明。",
              "businessHours": "10:00-22:00",
              "address": "神户市中央区波止场町5-5"
            },
            "ko": {
              "name": "고베 포트 타워(개)",
              "categoryLabel": "전망",
              "description": "리뉴얼 후 설명.",
              "businessHours": "10:00-22:00",
              "address": "고베시 주오구 하토바초 5-5"
            }
          }
        }
        """.trimIndent()

    private fun registerPortTower() =
        mockMvc
            .perform(
                post("/api/v1/tourism/spots")
                    .with(withRole(Role.OPERATOR))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(registerBody),
            )

    private fun registerPortTowerAndGetId(): String {
        val result = registerPortTower().andExpect(status().isCreated).andReturn()
        return JsonPath.read(result.response.contentAsString, "$.id")
    }

    @Test
    fun `POST で登録し 201 とモック互換 Spot JSON を返す`() {
        registerPortTower()
            .andExpect(status().isCreated)
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
            .andExpect(jsonPath("$.id").exists())
            .andExpect(jsonPath("$.name").value("Kobe Port Tower"))
            .andExpect(jsonPath("$.genre").value("landmark"))
            .andExpect(jsonPath("$.description").value("The symbol of Kobe."))
            .andExpect(jsonPath("$.coordinates.latitude").value(34.6826))
            .andExpect(jsonPath("$.coordinates.longitude").value(135.1863))
            .andExpect(jsonPath("$.address").value("5-5 Hatobacho, Chuo-ku, Kobe"))
            .andExpect(jsonPath("$.businessHours").value("9:00-23:00"))
            .andExpect(jsonPath("$.category.label").value("Landmark"))
            .andExpect(jsonPath("$.media.imageUrl").value("https://example.com/kobe-port-tower.webp"))
            // feature ① では rating は常に null（NON_NULL でキー自体が出ない）
            .andExpect(jsonPath("$.rating").doesNotExist())
            // 閲覧数は一覧・詳細だけで返す（#256 / #263）。登録では出さない
            .andExpect(jsonPath("$.viewCount").doesNotExist())
    }

    @Test
    fun `登録したスポットを GET lang=ja で取得できる`() {
        registerPortTower().andExpect(status().isCreated)

        mockMvc
            .perform(get("/api/v1/tourism/spots?lang=ja"))
            .andExpect(status().isOk)
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
            .andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].name").value("神戸ポートタワー"))
            .andExpect(jsonPath("$[0].category.label").value("ランドマーク"))
            .andExpect(jsonPath("$[0].coordinates.latitude").value(34.6826))
            .andExpect(jsonPath("$[0].media.imageUrl").value("https://example.com/kobe-port-tower.webp"))
            .andExpect(jsonPath("$[0].rating").doesNotExist())
            .andExpect(jsonPath("$[0].viewCount").value(0))
    }

    @Test
    fun `GET lang=en で英語ローカライズを返す`() {
        registerPortTower().andExpect(status().isCreated)

        mockMvc
            .perform(get("/api/v1/tourism/spots?lang=en"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$[0].name").value("Kobe Port Tower"))
            .andExpect(jsonPath("$[0].category.label").value("Landmark"))
            .andExpect(jsonPath("$[0].description").value("The symbol of Kobe."))
    }

    @Test
    fun `GET lang=zh で中国語ローカライズを返す`() {
        registerPortTower().andExpect(status().isCreated)

        mockMvc
            .perform(get("/api/v1/tourism/spots?lang=zh"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$[0].name").value("神户港塔"))
            .andExpect(jsonPath("$[0].category.label").value("地标"))
    }

    @Test
    fun `GET lang=ko で韓国語ローカライズを返す`() {
        registerPortTower().andExpect(status().isCreated)

        mockMvc
            .perform(get("/api/v1/tourism/spots?lang=ko"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$[0].name").value("고베 포트 타워"))
            .andExpect(jsonPath("$[0].category.label").value("랜드마크"))
    }

    @Test
    fun `未対応の言語コードは en へフォールバックする`() {
        registerPortTower().andExpect(status().isCreated)

        // fr は非対応言語コード → Language.of が null を返し en（DEFAULT）で解決
        mockMvc
            .perform(get("/api/v1/tourism/spots?lang=fr"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$[0].name").value("Kobe Port Tower"))
            .andExpect(jsonPath("$[0].category.label").value("Landmark"))
    }

    @Test
    fun `lang 未指定でも en で取得できる`() {
        registerPortTower().andExpect(status().isCreated)

        mockMvc
            .perform(get("/api/v1/tourism/spots"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$[0].name").value("Kobe Port Tower"))
    }

    @Test
    fun `登録したスポットを GET id lang=ja で取得できる`() {
        val spotId = registerPortTowerAndGetId()

        mockMvc
            .perform(get("/api/v1/tourism/spots/$spotId?lang=ja"))
            .andExpect(status().isOk)
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
            .andExpect(jsonPath("$.id").value(spotId))
            .andExpect(jsonPath("$.name").value("神戸ポートタワー"))
            .andExpect(jsonPath("$.address").value("神戸市中央区波止場町5-5"))
            .andExpect(jsonPath("$.rating").doesNotExist())
    }

    @Test
    fun `GET id は未認証でも閲覧数を返し、閲覧がまだ無ければ 0`() {
        val spotId = registerPortTowerAndGetId()

        mockMvc
            .perform(get("/api/v1/tourism/spots/$spotId?lang=ja"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.viewCount").value(0))
    }

    @Test
    fun `閲覧を記録すると次の GET id で閲覧数が増えている`() {
        val spotId = registerPortTowerAndGetId()
        repeat(2) {
            mockMvc.perform(post("/api/v1/tourism/spots/$spotId/views").with(fromUniqueIp())).andExpect(status().isNoContent)
        }

        mockMvc
            .perform(get("/api/v1/tourism/spots/$spotId?lang=ja"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.viewCount").value(2))
    }

    private fun recordView(spotId: String) =
        mockMvc.perform(post("/api/v1/tourism/spots/$spotId/views").with(fromUniqueIp())).andExpect(status().isNoContent)

    @Test
    fun `GET 一覧は未認証でも全スポットに閲覧数を載せ、閲覧が無いスポットは 0`() {
        val viewedId = registerPortTowerAndGetId()
        val notViewedId = registerPortTowerAndGetId()
        repeat(2) { recordView(viewedId) }

        mockMvc
            .perform(get("/api/v1/tourism/spots?lang=ja"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$", hasSize<Any>(2)))
            // キーが無い要素は $[*].viewCount に出てこないので、件数で「全スポットに載っている」を確かめる
            .andExpect(jsonPath("$[*].viewCount", hasSize<Any>(2)))
            .andExpect(jsonPath("$[?(@.id == '$viewedId')].viewCount", contains(2)))
            .andExpect(jsonPath("$[?(@.id == '$notViewedId')].viewCount", contains(0)))
    }

    @Test
    fun `GET 一覧の閲覧数は同じスポットの GET id の閲覧数と同じ`() {
        val spotId = registerPortTowerAndGetId()
        repeat(3) { recordView(spotId) }

        mockMvc
            .perform(get("/api/v1/tourism/spots/$spotId?lang=en"))
            .andExpect(jsonPath("$.viewCount").value(3))
        mockMvc
            .perform(get("/api/v1/tourism/spots?lang=en"))
            .andExpect(jsonPath("$[?(@.id == '$spotId')].viewCount", contains(3)))
    }

    @Test
    fun `GET id lang=en で英語ローカライズを返す`() {
        val spotId = registerPortTowerAndGetId()

        mockMvc
            .perform(get("/api/v1/tourism/spots/$spotId?lang=en"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.name").value("Kobe Port Tower"))
            .andExpect(jsonPath("$.address").value("5-5 Hatobacho, Chuo-ku, Kobe"))
    }

    @Test
    fun `GET id が未登録なら 404 と統一エラー JSON を返す`() {
        mockMvc
            .perform(get("/api/v1/tourism/spots/unknown-spot?lang=ja"))
            .andExpect(status().isNotFound)
            .andExpect(jsonPath("$.status").value(404))
            .andExpect(jsonPath("$.error").value("Not Found"))
            .andExpect(jsonPath("$.message").value("Spot not found: unknown-spot"))
    }

    @Test
    fun `DELETE id で ADMIN が削除すると 204 になり以後 GET は 404`() {
        val spotId = registerPortTowerAndGetId()

        mockMvc
            .perform(delete("/api/v1/tourism/spots/$spotId").with(withRole(Role.ADMIN)))
            .andExpect(status().isNoContent)

        mockMvc
            .perform(get("/api/v1/tourism/spots/$spotId?lang=ja"))
            .andExpect(status().isNotFound)
    }

    @Test
    fun `DELETE id は運営ロールだと 403（ADMIN 専用）`() {
        val spotId = registerPortTowerAndGetId()

        mockMvc
            .perform(delete("/api/v1/tourism/spots/$spotId").with(withRole(Role.OPERATOR)))
            .andExpect(status().isForbidden)
    }

    @Test
    fun `DELETE id が未登録なら 404 と統一エラー JSON を返す`() {
        mockMvc
            .perform(delete("/api/v1/tourism/spots/unknown-spot").with(withRole(Role.ADMIN)))
            .andExpect(status().isNotFound)
            .andExpect(jsonPath("$.status").value(404))
            .andExpect(jsonPath("$.error").value("Not Found"))
            .andExpect(jsonPath("$.message").value("Spot not found: unknown-spot"))
    }

    /**
     * PUT を実 Bean で通し、行ロック取得（`SELECT ... FOR UPDATE` / propagation=MANDATORY）と
     * 更新ユースケースのトランザクション境界が実際に成立することを end-to-end で確認する。
     */
    @Test
    fun `PUT で更新し 200 と更新後の Spot JSON を返す`() {
        val id = registerPortTowerAndGetId()

        mockMvc
            .perform(
                put("/api/v1/tourism/spots/$id?lang=ja")
                    .with(withRole(Role.OPERATOR))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(updateBody),
            ).andExpect(status().isOk)
            .andExpect(jsonPath("$.id").value(id))
            .andExpect(jsonPath("$.genre").value("gourmet"))
            .andExpect(jsonPath("$.name").value("神戸ポートタワー（改）"))
            .andExpect(jsonPath("$.media.imageUrl").value("https://example.com/renewed.webp"))

        // 更新後の状態が永続化されている（別リクエストで読み直す）
        mockMvc
            .perform(get("/api/v1/tourism/spots/$id?lang=ja"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.genre").value("gourmet"))
            .andExpect(jsonPath("$.media.imageUrl").value("https://example.com/renewed.webp"))
    }

    @Test
    fun `PUT で未登録の id なら 404 と統一エラー JSON を返す`() {
        mockMvc
            .perform(
                put("/api/v1/tourism/spots/unknown-spot")
                    .with(withRole(Role.OPERATOR))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(updateBody),
            ).andExpect(status().isNotFound)
            .andExpect(jsonPath("$.status").value(404))
            .andExpect(jsonPath("$.message").value("Spot not found: unknown-spot"))
    }
}
