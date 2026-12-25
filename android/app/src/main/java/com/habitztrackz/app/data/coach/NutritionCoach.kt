package com.habitztrackz.app.data.coach

import com.habitztrackz.app.data.local.tools.BodyWeightEntity
import com.habitztrackz.app.data.local.tools.FoodLogEntity
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

enum class MealType(val label: String) {
    BREAKFAST("Breakfast"),
    LUNCH("Lunch"),
    DINNER("Dinner"),
    SHAKE("Shake"),
    SNACK("Snack");

    companion object {
        val MAIN = listOf(BREAKFAST, LUNCH, DINNER)
        fun of(name: String?): MealType? = entries.firstOrNull { it.name == name }
    }
}

data class FoodTotals(val calories: Int, val proteinG: Int, val carbsG: Int, val fatG: Int)

fun List<FoodLogEntity>.totals() =
    FoodTotals(sumOf { it.calories }, sumOf { it.proteinG }, sumOf { it.carbsG }, sumOf { it.fatG })

/** The weekly verdict from the weigh-ins. [newCalories] / [newProteinG] are offered, never applied by themselves. */
data class WeeklyAdvice(val verdict: String, val text: String, val newCalories: Int? = null, val newProteinG: Int? = null)

/** Plain rules for the user's own plan. No AI, so they always give the same answer. */
object NutritionCoach {
    private const val FLAT_KG = 0.1
    private const val TOO_FAST_KG = 0.7

    /** Average of the weigh-ins in the 7 days that end [weeksAgo] weeks before [today]; null without weigh-ins. */
    fun weekAverage(weights: List<BodyWeightEntity>, today: LocalDate, weeksAgo: Int): Double? {
        val end = today.minusWeeks(weeksAgo.toLong())
        val start = end.minusDays(6)
        return weights.filter { w ->
            val d = runCatching { LocalDate.parse(w.dateIso) }.getOrNull()
            d != null && !d.isBefore(start) && !d.isAfter(end)
        }.map { it.weightKg }.takeIf { it.isNotEmpty() }?.average()
    }

    fun weekly(plan: NutritionPlan, weights: List<BodyWeightEntity>, today: LocalDate): WeeklyAdvice {
        val now = weekAverage(weights, today, 0)
        val last = weekAverage(weights, today, 1)
        val before = weekAverage(weights, today, 2)
        val proteinUp = plan.proteinRaiseToG.takeIf {
            it > plan.proteinG && plan.proteinRaiseAtKg > 0 && now != null && now > plan.proteinRaiseAtKg
        }
        val base = if (now == null || last == null) {
            WeeklyAdvice("Keep weighing in", "Weigh in 3–4 mornings a week. After two weeks you'll see if you eat enough.")
        } else {
            val change = now - last
            val previous = before?.let { last - it }
            val daysSinceChange = runCatching { ChronoUnit.DAYS.between(LocalDate.parse(plan.adjustedOnIso), today) }.getOrDefault(Long.MAX_VALUE)
            val canSuggest = daysSinceChange >= 14
            when {
                change > TOO_FAST_KG -> WeeklyAdvice(
                    "Slow down", "You gained %.1f kg this week. That is too fast. Eat about 150 kcal less, for example no peanut butter in the shake.".format(change),
                    newCalories = (plan.calories - 150).takeIf { canSuggest }
                )
                change < FLAT_KG && previous != null && previous < FLAT_KG && canSuggest -> WeeklyAdvice(
                    "Eat more", "Your weight has not gone up for two weeks. Add 200 kcal a day: 1 banana + 1 tbsp peanut butter, or 1 more roti at lunch and dinner.",
                    newCalories = plan.calories + 200
                )
                change < FLAT_KG -> WeeklyAdvice(
                    "Almost no change", "Hit your calories every day this week. If it stays the same next week, eat 200 kcal more."
                )
                change < plan.gainMinKg - 0.05 -> WeeklyAdvice(
                    "A little slow", "You gained %.1f kg. Aim for %.1f–%.1f kg a week, so don't miss any meal or the shake.".format(change, plan.gainMinKg, plan.gainMaxKg)
                )
                plan.startWeightKg > 0 && now - plan.startWeightKg >= 5 && canSuggest -> WeeklyAdvice(
                    "Time for more food", "You are %.1f kg heavier than when this target was set, so your body needs more. Add about 150 kcal a day.".format(now - plan.startWeightKg),
                    newCalories = plan.calories + 150
                )
                change > plan.gainMaxKg + 0.05 -> WeeklyAdvice(
                    "A little fast", "You gained %.1f kg. That is fine for one week. Keep your target and watch next week.".format(change)
                )
                else -> WeeklyAdvice("On track", "You gained %.1f kg this week. Keep eating your target.".format(change))
            }
        }
        return if (proteinUp == null) base
        else base.copy(text = base.text + " You are over ${trim(plan.proteinRaiseAtKg)} kg now, so raise protein to $proteinUp g.", newProteinG = proteinUp)
    }

    /** Weeks until the goal weight at the middle of the planned pace; null when it is reached or unknown. */
    fun weeksToGoal(plan: NutritionPlan, averageKg: Double?): Int? {
        val pace = (plan.gainMinKg + plan.gainMaxKg) / 2
        if (averageKg == null || plan.goalWeightKg <= averageKg || pace <= 0) return null
        return Math.ceil((plan.goalWeightKg - averageKg) / pace).toInt()
    }

    /** One line about a lunch or dinner plate; null for other meals. */
    fun plateVerdict(meal: MealType, total: FoodTotals): String? {
        if (meal != MealType.LUNCH && meal != MealType.DINNER) return null
        return when {
            total.calories < 750 -> "Light plate. Add " + when {
                total.proteinG < 20 -> "a bowl of dal, rajma or curd."
                else -> "1–2 roti or more rice."
            }
            total.calories <= 1100 -> "Good plate."
            else -> "Full plate."
        }
    }

    private data class Fix(val text: String, val calories: Int, val proteinG: Int, val soya: Boolean = false)

    private val FIXES = listOf(
        Fix("a glass of milk with 1 tbsp peanut butter", 245, 12),
        Fix("50 g (dry) soya chunks", 170, 26, soya = true),
        Fix("a banana and 4 dates", 195, 2),
        Fix("2 more roti", 200, 6)
    )

    /** The easiest food for what is missing tonight, or null when the day is close enough to the target. */
    fun eveningFix(caloriesLeft: Int, proteinLeft: Int, hadSoyaToday: Boolean): String? {
        if (caloriesLeft <= 400 && proteinLeft <= 20) return null
        var kcal = caloriesLeft
        var protein = proteinLeft
        val picked = mutableListOf<Fix>()
        val options = FIXES.filterNot { it.soya && hadSoyaToday }.toMutableList()
        while (picked.size < 3 && options.isNotEmpty() && (kcal > 100 || protein > 5)) {
            // Protein is the harder one to catch up on, so 1 g counts like 10 kcal.
            val best = options.minBy { abs(kcal - it.calories) + 10 * (protein - it.proteinG).coerceAtLeast(0) }
            picked += best
            options -= best
            kcal -= best.calories
            protein -= best.proteinG
        }
        return picked.joinToString(" + ") { it.text }
    }

    private fun trim(v: Double) = if (v % 1.0 == 0.0) v.toInt().toString() else v.toString()
}
