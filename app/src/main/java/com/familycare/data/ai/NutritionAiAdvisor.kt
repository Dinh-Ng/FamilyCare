package com.familycare.data.ai

import android.util.Log
import com.familycare.BuildConfig
import com.familycare.data.model.FamilyMember
import com.familycare.data.model.Meal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class AiSuggestedDish(
    val title: String,
    val perPersonCalories: Int,
    val ingredients: List<String>,
    val note: String
)

data class AiSuggestedMenu(
    val summaryReason: String,
    val dishes: List<AiSuggestedDish>
)

data class AffectedMemberWarning(
    val memberName: String,
    val issueType: String,
    val reason: String
)

data class DishSafetyAssessment(
    val isSafe: Boolean,
    val riskLevel: String,
    val affectedMembers: List<AffectedMemberWarning>,
    val advice: String
)

object NutritionAiAdvisor {

    private const val TAG = "NutritionAiDebug"
    private const val CONNECT_TIMEOUT_MS = 8000
    private const val READ_TIMEOUT_MS = 10000
    private const val MAX_SAFETY_CACHE_SIZE = 100
    private const val GEMINI_ENDPOINT =
        "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent"

    private val dishSafetyCache = ConcurrentHashMap<String, DishSafetyAssessment>()

    const val RISK_SAFE = "SAFE"
    const val RISK_CAUTION = "CAUTION"
    const val RISK_DANGER = "DANGER"

    const val ISSUE_ALLERGY = "ALLERGY"
    const val ISSUE_CHRONIC_DISEASE = "CHRONIC_DISEASE"

    /**
     * Suggests 1-3 Vietnamese family dishes tailored to all members' allergies, chronic diseases,
     * existing dishes in the target meal, and remaining calorie budget.
     */
    suspend fun suggestMenuForFamily(
        mealType: String,
        members: List<FamilyMember>,
        existingMeals: List<Meal> = emptyList(),
        existingCalories: Int = 0,
        servingCount: Int = 1,
        otherDayMealTitles: List<String> = emptyList(),
        previouslyShownTitles: List<String> = emptyList()
    ): Result<AiSuggestedMenu> = withContext(Dispatchers.IO) {
        val apiKey = BuildConfig.GEMINI_API_KEY.trim()
        if (apiKey.isBlank()) {
            Log.w(TAG, "GEMINI_API_KEY is blank; skipping AI menu suggestion.")
            return@withContext Result.failure(IllegalStateException("GEMINI_API_KEY is not configured"))
        }

        val safeServingCount = servingCount.coerceAtLeast(1)
        val (minPerPerson, maxPerPerson) = when (mealType) {
            Meal.TYPE_BREAKFAST -> 250 to 550
            else -> 400 to 800
        }
        val minTotalTarget = minPerPerson * safeServingCount
        val maxTotalTarget = maxPerPerson * safeServingCount
        val remainingMin = (minTotalTarget - existingCalories).coerceAtLeast(0)
        val remainingMax = (maxTotalTarget - existingCalories).coerceAtLeast(0)

        val mealLabel = when (mealType) {
            Meal.TYPE_BREAKFAST -> "Bữa sáng (BREAKFAST)"
            Meal.TYPE_DINNER -> "Bữa tối (DINNER)"
            else -> "Bữa trưa (LUNCH)"
        }
        val memberProfilesText = formatMemberProfiles(members)

        val existingMealsText = if (existingMeals.isEmpty()) {
            "Chưa có món nào"
        } else {
            existingMeals.joinToString("\n") { meal ->
                val dishesPart = if (meal.dishes.isNotEmpty()) {
                    " | Thành phần: ${meal.dishes.joinToString(", ")}"
                } else {
                    ""
                }
                "- ${meal.title.trim()} (${meal.calories} kcal)$dishesPart"
            }
        }

        val otherDayText = if (otherDayMealTitles.isEmpty()) {
            "Không có"
        } else {
            otherDayMealTitles.joinToString(", ")
        }

        val previouslyShownText = if (previouslyShownTitles.isEmpty()) {
            "Không có"
        } else {
            previouslyShownTitles.joinToString(", ")
        }

        val normalizedExistingNames = (
            existingMeals.flatMap { meal -> listOf(meal.title) + meal.dishes } +
                previouslyShownTitles
            )
            .map { it.trim().lowercase(Locale.getDefault()) }
            .filter { it.isNotEmpty() }
            .toSet()

        val prompt = """
Bạn là chuyên gia dinh dưỡng gia đình Việt Nam. Hãy đề xuất thực đơn bổ sung cho $mealLabel phục vụ $safeServingCount người ăn.

Hồ sơ sức khỏe các thành viên trong gia đình:
$memberProfilesText

Ngữ cảnh bữa ăn hiện tại ($mealLabel):
- Các món đã có sẵn trong bữa này:
$existingMealsText
- Tổng calo đã có trong bữa này: $existingCalories kcal
- Mục tiêu tham chiếu Cân đối cho $safeServingCount người: $minTotalTarget–$maxTotalTarget kcal ($minPerPerson–$maxPerPerson kcal/người).
- Phần calo còn thiếu dự kiến: khoảng $remainingMin–$remainingMax kcal.
- Các món đã ăn ở bữa khác trong cùng ngày (hạn chế lặp lại): $otherDayText
- Các món vừa gợi ý trước đó (không lặp lại): $previouslyShownText

Yêu cầu bắt buộc:
1. Loại bỏ hoàn toàn mọi nguyên liệu hoặc gia vị có thể gây dị ứng cho bất kỳ thành viên nào.
2. Điều chỉnh món ăn, nguyên liệu và cách chế biến phù hợp với bệnh nền (ví dụ: giảm muối/mắm với người tăng huyết áp; giảm đường/tinh bột nhanh với người tiểu đường; hạn chế hải sản/thịt đỏ/nội tạng giàu purin với người gout; giảm dầu mỡ/chất béo bão hòa với người mỡ máu...).
3. TUYỆT ĐỐI KHÔNG gợi ý trùng tên món chính hoặc món thành phần đã có sẵn trong bữa này; hạn chế trùng các món ở bữa khác trong ngày. Nếu bữa đã có món mặn, hãy ưu tiên gợi ý món canh, món rau hoặc món phụ bổ trợ để mâm cơm hài hòa.
4. Điều chỉnh số lượng món gợi ý (từ 1 đến 3 món) và mức "perPersonCalories" sao cho tổng ($existingCalories + tổng (perPersonCalories * $safeServingCount) của các món gợi ý) nằm gọn trong ngưỡng Cân đối ($minTotalTarget–$maxTotalTarget kcal). Nếu bữa hiện tại đã đủ hoặc vượt ngưỡng năng lượng ($existingCalories >= $minTotalTarget kcal), chỉ gợi ý 1–2 món nhẹ thanh đạm (ví dụ canh rau hoặc tráng miệng ít calo) và ghi rõ trong "summaryReason" rằng bữa ăn hiện đã đủ năng lượng.
5. Trong "summaryReason" (1-2 câu tiếng Việt), nhắc cụ thể sự kết hợp với món đã có sẵn (nếu đã có món) và lý do phù hợp sức khỏe gia đình.
6. Trả về JSON thuần theo đúng schema sau (không kèm markdown hay giải thích ngoài JSON):
{
  "summaryReason": "1-2 câu ngắn gọn tiếng Việt giải thích sự kết hợp món mới với món đã có và mức độ phù hợp thành viên",
  "dishes": [
    {
      "title": "Tên món ăn ngắn gọn",
      "perPersonCalories": 250,
      "ingredients": ["nguyên liệu 1", "nguyên liệu 2", "nguyên liệu 3"],
      "note": "Ghi chú ngắn cách chế biến phù hợp sức khỏe"
    }
  ]
}
        """.trimIndent()

        runCatching {
            val rawJson = callGeminiApi(apiKey, prompt)
            val parsed = parseSuggestedMenu(rawJson)
            val filteredDishes = parsed.dishes.filterNot { dish ->
                dish.title.trim().lowercase(Locale.getDefault()) in normalizedExistingNames
            }
            if (filteredDishes.isEmpty()) {
                throw IllegalStateException("AI returned only duplicate dishes")
            }
            parsed.copy(dishes = filteredDishes)
        }.onFailure { error ->
            Log.w(TAG, "suggestMenuForFamily failed: ${error.message}", error)
        }
    }

    fun clearSafetyCache() {
        dishSafetyCache.clear()
        Log.d(TAG, "Safety cache cleared")
    }

    /**
     * Normalizes Vietnamese text for accent-insensitive, punctuation-free whole-term matching.
     */
    fun normalizeForMatch(raw: String): String {
        if (raw.isBlank()) return ""
        val replacedD = raw.replace('đ', 'd').replace('Đ', 'd')
        val decomposed = Normalizer.normalize(replacedD, Normalizer.Form.NFD)
        val withoutDiacritics = COMBINING_DIACRITICS_REGEX.replace(decomposed, "")
        val lower = withoutDiacritics.lowercase(Locale.US)
        val alnumSpaces = NON_ALNUM_REGEX.replace(lower, " ")
        return MULTI_SPACE_REGEX.replace(alnumSpaces, " ").trim()
    }

    /**
     * Checks whether [normalizedText] contains [normalizedTerm] on word/phrase boundaries.
     */
    fun containsWholeTerm(normalizedText: String, normalizedTerm: String): Boolean {
        if (normalizedText.isBlank() || normalizedTerm.isBlank()) return false
        val pattern = Regex("(^|\\s)${Regex.escape(normalizedTerm)}(\\s|$)")
        return pattern.containsMatchIn(normalizedText)
    }

    private fun summarizeMembersForLog(members: List<FamilyMember>): String {
        if (members.isEmpty()) return "none"
        return members.joinToString("; ") { m ->
            val allergies = m.healthProfile.allergies.map { it.trim() }.filter { it.isNotEmpty() }
            val diseases = m.healthProfile.chronicDiseases.map { it.trim() }.filter { it.isNotEmpty() }
            "${m.uid}:allergies=${allergies.joinToString(",")}/diseases=${diseases.joinToString(",")}"
        }
    }

    private val COMBINING_DIACRITICS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")
    private val NON_ALNUM_REGEX = Regex("[^a-z0-9\\s]")
    private val MULTI_SPACE_REGEX = Regex("\\s+")

    /**
     * Checks whether a dish and its ingredients pose allergy or chronic-disease risks for any family member.
     */
    suspend fun checkDishHealthSafety(
        dishTitle: String,
        ingredients: List<String>,
        note: String,
        members: List<FamilyMember>,
        caller: String = "Unknown"
    ): Result<DishSafetyAssessment> = withContext(Dispatchers.IO) {
        val memberSummary = summarizeMembersForLog(members)
        if (members.isEmpty()) {
            Log.w(
                TAG,
                "caller=$caller membersCount=0 [$memberSummary] branch=emptyMembers isSafe=true affected=0 (not cached)"
            )
            return@withContext Result.success(
                DishSafetyAssessment(
                    isSafe = true,
                    riskLevel = RISK_SAFE,
                    affectedMembers = emptyList(),
                    advice = ""
                )
            )
        }

        val hasAnyMedicalCondition = members.any { member ->
            member.healthProfile.allergies.any { it.isNotBlank() } ||
                member.healthProfile.chronicDiseases.any { it.isNotBlank() }
        }
        if (!hasAnyMedicalCondition) {
            Log.d(
                TAG,
                "caller=$caller membersCount=${members.size} [$memberSummary] branch=fastPath isSafe=true affected=0"
            )
            return@withContext Result.success(
                DishSafetyAssessment(
                    isSafe = true,
                    riskLevel = RISK_SAFE,
                    affectedMembers = emptyList(),
                    advice = ""
                )
            )
        }

        val cacheKey = buildSafetyCacheKey(dishTitle, ingredients, note, members)
        dishSafetyCache[cacheKey]?.let { cached ->
            Log.d(
                TAG,
                "caller=$caller membersCount=${members.size} [$memberSummary] branch=cacheHit isSafe=${cached.isSafe} affected=${cached.affectedMembers.size}"
            )
            return@withContext Result.success(cached)
        }

        val localAllergyHit = buildLocalAllergyFallback(
            dishTitle = dishTitle,
            ingredients = ingredients,
            note = note,
            members = members
        )

        val apiKey = BuildConfig.GEMINI_API_KEY.trim()
        if (apiKey.isBlank()) {
            Log.w(
                TAG,
                "caller=$caller membersCount=${members.size} [$memberSummary] branch=aiFallback (blank API key) isSafe=${localAllergyHit.isSafe} affected=${localAllergyHit.affectedMembers.size}"
            )
            return@withContext Result.failure(IllegalStateException("GEMINI_API_KEY is not configured"))
        }

        val memberProfilesText = formatMemberProfiles(members)
        val ingredientsText = if (ingredients.isEmpty()) "Không liệt kê riêng" else ingredients.joinToString(", ")
        val noteText = note.ifBlank { "Không có" }

        val prompt = """
Bạn là chuyên gia dinh dưỡng lâm sàng. Hãy đánh giá độ an toàn của món ăn dưới đây đối với hồ sơ dị ứng và bệnh nền của từng thành viên trong gia đình.

Thông tin món ăn:
- Tên món: $dishTitle
- Thành phần: $ingredientsText
- Ghi chú món ăn: $noteText

Hồ sơ sức khỏe các thành viên:
$memberProfilesText

Yêu cầu:
1. Kiểm tra cả nguy cơ dị ứng (kể cả thành phần ẩn phổ biến trong món Việt Nam như tôm/cá/nước mắm/đậu phộng/trứng/sữa...) và nguy cơ làm nặng thêm bệnh nền (tăng huyết áp, tiểu đường, gout, mỡ máu, tim mạch, thận, dạ dày...).
2. Nếu an toàn cho tất cả thành viên, đặt "isSafe": true, "riskLevel": "SAFE", "affectedMembers": [].
3. Nếu có rủi ro, đặt "isSafe": false, "riskLevel": "CAUTION" hoặc "DANGER", liệt kê rõ từng thành viên bị ảnh hưởng với "issueType" chỉ nhận "ALLERGY" hoặc "CHRONIC_DISEASE".
4. Trả về JSON thuần theo đúng schema sau (không kèm markdown hay văn bản ngoài JSON):
{
  "isSafe": true,
  "riskLevel": "SAFE",
  "affectedMembers": [
    {
      "memberName": "Tên thành viên",
      "issueType": "ALLERGY",
      "reason": "Lý do ngắn gọn bằng tiếng Việt"
    }
  ],
  "advice": "Lời khuyên ngắn gọn điều chỉnh cách nấu hoặc ăn nếu cần"
}
        """.trimIndent()

        runCatching {
            val rawJson = callGeminiApi(apiKey, prompt)
            val aiAssessment = parseSafetyAssessment(rawJson)
            if (aiAssessment.isSafe && !localAllergyHit.isSafe) {
                val merged = DishSafetyAssessment(
                    isSafe = false,
                    riskLevel = RISK_DANGER,
                    affectedMembers = localAllergyHit.affectedMembers,
                    advice = localAllergyHit.advice.ifBlank { aiAssessment.advice }
                )
                Log.d(
                    TAG,
                    "caller=$caller membersCount=${members.size} [$memberSummary] branch=localMerge isSafe=${merged.isSafe} affected=${merged.affectedMembers.size}"
                )
                merged
            } else if (!aiAssessment.isSafe && !localAllergyHit.isSafe) {
                val existingKeys = aiAssessment.affectedMembers
                    .map { "${normalizeForMatch(it.memberName)}_${it.issueType}" }
                    .toMutableSet()
                val mergedWarnings = aiAssessment.affectedMembers.toMutableList()
                for (warning in localAllergyHit.affectedMembers) {
                    val key = "${normalizeForMatch(warning.memberName)}_${warning.issueType}"
                    if (existingKeys.add(key)) {
                        mergedWarnings.add(warning)
                    }
                }
                val merged = aiAssessment.copy(
                    affectedMembers = mergedWarnings,
                    riskLevel = if (aiAssessment.riskLevel == RISK_DANGER || localAllergyHit.riskLevel == RISK_DANGER) RISK_DANGER else aiAssessment.riskLevel
                )
                Log.d(
                    TAG,
                    "caller=$caller membersCount=${members.size} [$memberSummary] branch=aiSuccess isSafe=${merged.isSafe} affected=${merged.affectedMembers.size}"
                )
                merged
            } else {
                Log.d(
                    TAG,
                    "caller=$caller membersCount=${members.size} [$memberSummary] branch=aiSuccess isSafe=${aiAssessment.isSafe} affected=${aiAssessment.affectedMembers.size}"
                )
                aiAssessment
            }
        }.onSuccess { assessment ->
            if (dishSafetyCache.size >= MAX_SAFETY_CACHE_SIZE) {
                val overflowCount = dishSafetyCache.size - MAX_SAFETY_CACHE_SIZE + 1
                dishSafetyCache.keys.take(overflowCount).forEach { dishSafetyCache.remove(it) }
            }
            dishSafetyCache[cacheKey] = assessment
        }.onFailure { error ->
            Log.w(
                TAG,
                "caller=$caller membersCount=${members.size} [$memberSummary] branch=aiFallback error=${error.message}",
                error
            )
        }
    }

    private fun buildSafetyCacheKey(
        dishTitle: String,
        ingredients: List<String>,
        note: String,
        members: List<FamilyMember>
    ): String {
        val normalizedTitle = normalizeForMatch(dishTitle)
        val normalizedIngredients = ingredients
            .map { normalizeForMatch(it) }
            .filter { it.isNotEmpty() }
            .sorted()
            .joinToString(",")
        val normalizedNote = normalizeForMatch(note)
        val normalizedMembers = members
            .sortedBy { it.uid.trim() }
            .joinToString(";") { member ->
                val allergies = member.healthProfile.allergies
                    .map { normalizeForMatch(it) }
                    .filter { it.isNotEmpty() }
                    .sorted()
                    .joinToString(",")
                val diseases = member.healthProfile.chronicDiseases
                    .map { normalizeForMatch(it) }
                    .filter { it.isNotEmpty() }
                    .sorted()
                    .joinToString(",")
                "${member.uid.trim()}|$allergies|$diseases"
            }
        return "$normalizedTitle||$normalizedIngredients||$normalizedNote||$normalizedMembers"
    }

    /**
     * Local keyword-based allergy fallback when AI is unavailable or unconfigured.
     */
    fun buildLocalAllergyFallback(
        dishTitle: String,
        ingredients: List<String>,
        note: String = "",
        members: List<FamilyMember>
    ): DishSafetyAssessment {
        val haystack = normalizeForMatch((listOf(dishTitle) + ingredients + listOf(note)).joinToString(" "))

        if (haystack.isBlank()) {
            return DishSafetyAssessment(
                isSafe = true,
                riskLevel = RISK_SAFE,
                affectedMembers = emptyList(),
                advice = ""
            )
        }

        val warnings = mutableListOf<AffectedMemberWarning>()
        val seenKeys = mutableSetOf<String>()
        for (member in members) {
            val memberName = member.displayName.ifBlank { member.relation.ifBlank { "Thành viên" } }
            val allergies = member.healthProfile.allergies.map { it.trim() }.filter { it.isNotEmpty() }
            for (allergy in allergies) {
                val expanded = expandAllergyTerms(listOf(allergy))
                if (expanded.any { keyword -> containsWholeTerm(haystack, keyword) }) {
                    val key = "${memberName}_$allergy"
                    if (seenKeys.add(key)) {
                        warnings.add(
                            AffectedMemberWarning(
                                memberName = memberName,
                                issueType = ISSUE_ALLERGY,
                                reason = "Có khả năng chứa thành phần gây dị ứng ($allergy)."
                            )
                        )
                    }
                }
            }
        }

        return if (warnings.isEmpty()) {
            DishSafetyAssessment(
                isSafe = true,
                riskLevel = RISK_SAFE,
                affectedMembers = emptyList(),
                advice = ""
            )
        } else {
            DishSafetyAssessment(
                isSafe = false,
                riskLevel = RISK_DANGER,
                affectedMembers = warnings,
                advice = "Kiểm tra kỹ nguyên liệu và gia vị trước khi chế biến cho gia đình."
            )
        }
    }

    fun expandAllergyTerms(rawTerms: List<String>): Set<String> {
        val expanded = mutableSetOf<String>()
        for (term in rawTerms) {
            val normalized = normalizeForMatch(term)
            if (normalized.isEmpty()) continue
            expanded.add(normalized)
            when {
                containsWholeTerm(normalized, "hai san") || normalized.contains("hai san") -> {
                    expanded.addAll(
                        listOf(
                            "hai san", "tom", "cua", "ghe", "muc", "ngao",
                            "ngheu", "so", "oc", "hen", "hau", "tep", "ca", "rong bien"
                        )
                    )
                }
                containsWholeTerm(normalized, "dau phong") || containsWholeTerm(normalized, "lac") -> {
                    expanded.addAll(listOf("dau phong", "lac"))
                }
                containsWholeTerm(normalized, "sua") -> expanded.add("sua")
                containsWholeTerm(normalized, "trung") -> expanded.add("trung")
                containsWholeTerm(normalized, "thit bo") || normalized == "bo" -> {
                    expanded.addAll(listOf("thit bo", "bo"))
                }
                containsWholeTerm(normalized, "thit ga") || normalized == "ga" -> {
                    expanded.addAll(listOf("thit ga", "ga"))
                }
            }
        }
        return expanded
    }

    private fun formatMemberProfiles(members: List<FamilyMember>): String {
        if (members.isEmpty()) return "- Chưa có thông tin thành viên"
        return members.joinToString("\n") { member ->
            val name = member.displayName.ifBlank { member.relation.ifBlank { "Thành viên" } }
            val relationPart = if (member.relation.isNotBlank() && member.relation != name) {
                " (${member.relation})"
            } else {
                ""
            }
            val allergies = member.healthProfile.allergies
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .ifEmpty { listOf("Không") }
                .joinToString(", ")
            val diseases = member.healthProfile.chronicDiseases
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .ifEmpty { listOf("Không") }
                .joinToString(", ")
            "- $name$relationPart: Dị ứng [$allergies]; Bệnh nền [$diseases]"
        }
    }

    private fun callGeminiApi(apiKey: String, prompt: String): String {
        val url = URL("$GEMINI_ENDPOINT?key=$apiKey")
        val connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        }

        return try {
            val requestBody = JSONObject().apply {
                put(
                    "contents",
                    JSONArray().put(
                        JSONObject().put(
                            "parts",
                            JSONArray().put(JSONObject().put("text", prompt))
                        )
                    )
                )
                put(
                    "generationConfig",
                    JSONObject().apply {
                        put("responseMimeType", "application/json")
                        put("temperature", 0.3)
                    }
                )
            }

            OutputStreamWriter(connection.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(requestBody.toString())
                writer.flush()
            }

            val statusCode = connection.responseCode
            val stream = if (statusCode in 200..299) connection.inputStream else connection.errorStream
            val responseText = stream?.let { input ->
                BufferedReader(InputStreamReader(input, Charsets.UTF_8)).use { it.readText() }
            }.orEmpty()

            if (statusCode !in 200..299) {
                throw IllegalStateException("Gemini HTTP $statusCode: $responseText")
            }

            extractTextFromGeminiResponse(responseText)
        } finally {
            connection.disconnect()
        }
    }

    private fun extractTextFromGeminiResponse(responseBody: String): String {
        val root = JSONObject(responseBody)
        val candidates = root.optJSONArray("candidates")
            ?: throw IllegalStateException("Missing candidates in Gemini response")
        if (candidates.length() == 0) {
            throw IllegalStateException("Empty candidates in Gemini response")
        }
        val firstCandidate = candidates.getJSONObject(0)
        val content = firstCandidate.optJSONObject("content")
            ?: throw IllegalStateException("Missing content in Gemini candidate")
        val parts = content.optJSONArray("parts")
            ?: throw IllegalStateException("Missing parts in Gemini content")
        if (parts.length() == 0) {
            throw IllegalStateException("Empty parts in Gemini content")
        }
        val rawText = parts.getJSONObject(0).optString("text", "").trim()
        if (rawText.isBlank()) {
            throw IllegalStateException("Empty text in Gemini part")
        }
        return stripMarkdownFences(rawText)
    }

    private fun stripMarkdownFences(text: String): String {
        var cleaned = text.trim()
        if (cleaned.startsWith("```")) {
            val firstNewline = cleaned.indexOf('\n')
            if (firstNewline != -1) {
                cleaned = cleaned.substring(firstNewline + 1)
            }
            if (cleaned.endsWith("```")) {
                cleaned = cleaned.substring(0, cleaned.length - 3)
            }
        }
        return cleaned.trim()
    }

    private fun parseSuggestedMenu(jsonText: String): AiSuggestedMenu {
        val obj = JSONObject(jsonText)
        val summaryReason = obj.optString("summaryReason", "").trim()
        val dishesArray = obj.optJSONArray("dishes")
            ?: throw IllegalStateException("Missing dishes array in AI menu")

        val dishes = mutableListOf<AiSuggestedDish>()
        for (i in 0 until dishesArray.length()) {
            val item = dishesArray.optJSONObject(i) ?: continue
            val title = item.optString("title", "").trim()
            if (title.isBlank()) continue
            val perPersonCalories = item.optInt("perPersonCalories", 200).coerceAtLeast(0)
            val ingredientsJson = item.optJSONArray("ingredients")
            val ingredients = mutableListOf<String>()
            if (ingredientsJson != null) {
                for (j in 0 until ingredientsJson.length()) {
                    val ing = ingredientsJson.optString(j, "").trim()
                    if (ing.isNotEmpty()) ingredients.add(ing)
                }
            }
            val note = item.optString("note", "").trim()
            dishes.add(
                AiSuggestedDish(
                    title = title,
                    perPersonCalories = perPersonCalories,
                    ingredients = ingredients,
                    note = note
                )
            )
        }

        if (dishes.isEmpty()) {
            throw IllegalStateException("AI returned 0 valid dishes")
        }

        return AiSuggestedMenu(
            summaryReason = summaryReason,
            dishes = dishes.take(3)
        )
    }

    private fun parseSafetyAssessment(jsonText: String): DishSafetyAssessment {
        val obj = JSONObject(jsonText)
        val isSafe = obj.optBoolean("isSafe", true)
        val rawRiskLevel = obj.optString("riskLevel", if (isSafe) RISK_SAFE else RISK_CAUTION)
            .trim()
            .uppercase(Locale.US)
        val riskLevel = when (rawRiskLevel) {
            RISK_SAFE, RISK_CAUTION, RISK_DANGER -> rawRiskLevel
            else -> if (isSafe) RISK_SAFE else RISK_CAUTION
        }

        val affectedList = mutableListOf<AffectedMemberWarning>()
        val affectedArray = obj.optJSONArray("affectedMembers")
        if (affectedArray != null) {
            for (i in 0 until affectedArray.length()) {
                val item = affectedArray.optJSONObject(i) ?: continue
                val memberName = item.optString("memberName", "Thành viên").trim()
                    .ifBlank { "Thành viên" }
                val rawIssueType = item.optString("issueType", ISSUE_CHRONIC_DISEASE)
                    .trim()
                    .uppercase(Locale.US)
                val issueType = if (rawIssueType == ISSUE_ALLERGY) ISSUE_ALLERGY else ISSUE_CHRONIC_DISEASE
                val reason = item.optString("reason", "").trim()
                    .ifBlank { "Cần lưu ý khi sử dụng món ăn này." }
                affectedList.add(
                    AffectedMemberWarning(
                        memberName = memberName,
                        issueType = issueType,
                        reason = reason
                    )
                )
            }
        }

        val finalIsSafe = isSafe && affectedList.isEmpty()
        val advice = obj.optString("advice", "").trim()

        return DishSafetyAssessment(
            isSafe = finalIsSafe,
            riskLevel = if (finalIsSafe) RISK_SAFE else riskLevel,
            affectedMembers = affectedList,
            advice = advice
        )
    }
}
