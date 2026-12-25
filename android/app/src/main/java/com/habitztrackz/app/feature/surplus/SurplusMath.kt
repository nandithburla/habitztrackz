package com.habitztrackz.app.feature.surplus

import com.habitztrackz.app.data.coach.NutritionPlan
import com.habitztrackz.app.data.local.tools.BodyWeightEntity
import com.habitztrackz.app.data.local.tools.SurplusProfileEntity
import java.time.LocalDate
import kotlin.math.roundToInt

enum class Sex(val label: String) { MALE("Male"), FEMALE("Female") }

enum class ActivityLevel(val label: String, val detail: String, val factor: Double) {
    SEDENTARY("Sedentary", "Desk job, little exercise", 1.2),
    LIGHT("Light", "Exercise 1–3 days a week", 1.375),
    MODERATE("Moderate", "Exercise 3–5 days a week", 1.55),
    VERY_ACTIVE("Very active", "Hard training 6–7 days a week", 1.725),
    ATHLETE("Athlete", "Training twice a day or a physical job", 1.9)
}

enum class SurplusGoal(val label: String, val detail: String, val surplus: Int?) {
    MAINTAIN("Maintain", "Stay at the same weight", 0),
    LEAN_BULK("Lean bulk", "+250 kcal · slow gain, least fat", 250),
    BULK("Bulk", "+500 kcal · faster gain", 500),
    CUSTOM("Custom", "Choose your own surplus", null)
}

data class SurplusPlan(
    val bmr: Int,
    val maintenance: Int,
    val surplus: Int,
    val target: Int,
    val proteinG: Int,
    val fatG: Int,
    val carbsG: Int,
    /** Expected change in kg per week from the surplus alone (7700 kcal ≈ 1 kg). */
    val weeklyGainKg: Double
)

/** Progress over the last weeks, from the weigh-ins. */
data class WeightTrend(
    val latestKg: Double?,
    val averageThisWeek: Double?,
    val averageLastWeek: Double?,
    val weeklyChangeKg: Double?,
    val advice: String
)

object SurplusMath {
    const val KCAL_PER_KG = 7700.0

    fun sex(p: SurplusProfileEntity) = runCatching { Sex.valueOf(p.sex) }.getOrDefault(Sex.MALE)
    fun activity(p: SurplusProfileEntity) = runCatching { ActivityLevel.valueOf(p.activity) }.getOrDefault(ActivityLevel.MODERATE)
    fun goal(p: SurplusProfileEntity) = runCatching { SurplusGoal.valueOf(p.goal) }.getOrDefault(SurplusGoal.LEAN_BULK)

    /** Mifflin-St Jeor resting energy, the most accurate simple formula for most people. */
    fun bmr(sex: Sex, age: Int, heightCm: Double, weightKg: Double): Double =
        10 * weightKg + 6.25 * heightCm - 5 * age + if (sex == Sex.MALE) 5 else -161

    fun plan(p: SurplusProfileEntity): SurplusPlan {
        val bmr = bmr(sex(p), p.age, p.heightCm, p.weightKg)
        val maintenance = bmr * activity(p).factor
        val surplus = goal(p).surplus ?: p.customSurplus.coerceIn(-1000, 1500)
        val target = (maintenance + surplus).roundToInt()
        val protein = (p.proteinPerKg * p.weightKg).roundToInt()
        val fat = (target * 0.25 / 9).roundToInt()
        val carbs = ((target - protein * 4 - fat * 9) / 4.0).roundToInt().coerceAtLeast(0)
        return SurplusPlan(
            bmr = bmr.roundToInt(),
            maintenance = maintenance.roundToInt(),
            surplus = surplus,
            target = target,
            proteinG = protein,
            fatG = fat,
            carbsG = carbs,
            weeklyGainKg = surplus * 7 / KCAL_PER_KG
        )
    }

    /** The user's own fixed targets when a plan was imported, otherwise the calculated ones. */
    fun plan(p: SurplusProfileEntity, own: NutritionPlan?): SurplusPlan {
        val calculated = plan(p)
        if (own == null) return calculated
        val fat = own.fatG.takeIf { it > 0 } ?: (own.calories * 0.25 / 9).roundToInt()
        val surplus = own.calories - calculated.maintenance
        return calculated.copy(
            surplus = surplus,
            target = own.calories,
            proteinG = own.proteinG,
            fatG = fat,
            carbsG = own.carbsG.takeIf { it > 0 } ?: ((own.calories - own.proteinG * 4 - fat * 9) / 4.0).roundToInt().coerceAtLeast(0),
            weeklyGainKg = surplus * 7 / KCAL_PER_KG
        )
    }

    /** Compares this week's average weight with last week's and suggests a calorie change. */
    fun trend(weights: List<BodyWeightEntity>, goal: SurplusGoal, today: LocalDate): WeightTrend {
        val parsed = weights.mapNotNull { w -> runCatching { LocalDate.parse(w.dateIso) to w.weightKg }.getOrNull() }
            .sortedBy { it.first }
        val latest = parsed.lastOrNull()?.second
        fun avg(from: LocalDate, to: LocalDate) = parsed.filter { !it.first.isBefore(from) && !it.first.isAfter(to) }
            .map { it.second }.takeIf { it.isNotEmpty() }?.average()
        val thisWeek = avg(today.minusDays(6), today)
        val lastWeek = avg(today.minusDays(13), today.minusDays(7))
        val change = if (thisWeek != null && lastWeek != null) thisWeek - lastWeek else null

        val advice = when {
            parsed.isEmpty() -> "Log your weight each morning to see how the plan is working."
            change == null -> "Keep logging. After two weeks of weigh-ins you'll see your weekly trend here."
            goal == SurplusGoal.MAINTAIN -> when {
                change > 0.2 -> "You're gaining. Eat about 150 kcal less per day to hold your weight."
                change < -0.2 -> "You're losing. Eat about 150 kcal more per day to hold your weight."
                else -> "Steady. Your calories are right for maintaining."
            }
            else -> {
                // A good rate for gaining is about 0.25–0.5 % of body weight per week.
                val ref = thisWeek ?: latest ?: 70.0
                val low = ref * 0.0025
                val high = ref * 0.005
                when {
                    change < low -> "Gaining slower than planned. Add about 150 kcal a day."
                    change > high * 1.5 -> "Gaining fast, so some of it may be fat. Eat about 150 kcal less a day."
                    else -> "On track. Keep eating your target and training hard."
                }
            }
        }
        return WeightTrend(latest, thisWeek, lastWeek, change, advice)
    }
}
