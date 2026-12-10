package com.habitztrackz.app.data.local.mapper

import com.habitztrackz.app.data.local.entity.AchievementEntity
import com.habitztrackz.app.data.local.entity.HabitEntity
import com.habitztrackz.app.data.local.entity.HabitRecordEntity
import com.habitztrackz.app.data.local.entity.HabitReminderEntity
import com.habitztrackz.app.data.local.entity.HabitScheduleVersionEntity
import com.habitztrackz.app.data.local.entity.JournalEntryEntity
import com.habitztrackz.app.data.local.entity.LocalProfileEntity
import com.habitztrackz.app.data.local.entity.PersonalChallengeEntity
import com.habitztrackz.app.data.local.entity.SocialChallengeCacheEntity
import com.habitztrackz.app.domain.model.Achievement
import com.habitztrackz.app.domain.model.AchievementCategory
import com.habitztrackz.app.domain.model.ChallengeGoalType
import com.habitztrackz.app.domain.model.ChallengeStatus
import com.habitztrackz.app.domain.model.Habit
import com.habitztrackz.app.domain.model.HabitPriority
import com.habitztrackz.app.domain.model.HabitRecord
import com.habitztrackz.app.domain.model.HabitReminder
import com.habitztrackz.app.domain.model.HabitScheduleVersion
import com.habitztrackz.app.domain.model.HabitStatus
import com.habitztrackz.app.domain.model.HabitType
import com.habitztrackz.app.domain.model.JournalEntry
import com.habitztrackz.app.domain.model.JournalMood
import com.habitztrackz.app.domain.model.LocalProfile
import com.habitztrackz.app.domain.model.PersonalChallenge
import com.habitztrackz.app.domain.model.ScheduleType
import com.habitztrackz.app.domain.model.SkipBehavior
import com.habitztrackz.app.domain.model.SocialChallenge
import com.habitztrackz.app.domain.model.SocialJoinRequest
import com.habitztrackz.app.domain.model.SocialMembership
import com.habitztrackz.app.domain.model.SocialParticipant
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.LocalDate

private val mapperJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

fun LocalProfileEntity.toDomain() = LocalProfile(
    id = id,
    displayName = displayName,
    photoPath = photoPath,
    anonymousSocialId = anonymousSocialId,
    socialDisplayName = socialDisplayName,
    onboardingCompleted = onboardingCompleted,
    createdAtEpochMs = createdAtEpochMs
)

fun LocalProfile.toEntity() = LocalProfileEntity(
    id = id,
    displayName = displayName,
    photoPath = photoPath,
    anonymousSocialId = anonymousSocialId,
    socialDisplayName = socialDisplayName,
    onboardingCompleted = onboardingCompleted,
    createdAtEpochMs = createdAtEpochMs
)

fun HabitEntity.toDomain() = Habit(
    id = id,
    name = name,
    description = description,
    type = runCatching { HabitType.valueOf(type) }.getOrDefault(HabitType.YES_NO),
    category = category,
    groupName = groupName,
    iconName = iconName,
    colorHex = colorHex,
    customImagePath = customImagePath,
    targetValue = targetValue,
    unit = unit,
    priority = runCatching { HabitPriority.valueOf(priority) }.getOrDefault(HabitPriority.MEDIUM),
    startDate = runCatching { LocalDate.parse(startDateIso) }.getOrDefault(LocalDate.now()),
    isPaused = isPaused,
    pausedFromDate = pausedFromDateIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
    isArchived = isArchived,
    skipBehavior = runCatching { SkipBehavior.valueOf(skipBehavior) }.getOrDefault(SkipBehavior.PRESERVE_STREAK),
    autoComplete = autoComplete,
    retainAboveTarget = retainAboveTarget,
    createdAtEpochMs = createdAtEpochMs,
    updatedAtEpochMs = updatedAtEpochMs
)

fun Habit.toEntity() = HabitEntity(
    id = id,
    name = name,
    description = description,
    type = type.name,
    category = category,
    groupName = groupName,
    iconName = iconName,
    colorHex = colorHex,
    customImagePath = customImagePath,
    targetValue = targetValue,
    unit = unit,
    priority = priority.name,
    startDateIso = startDate.toString(),
    isPaused = isPaused,
    pausedFromDateIso = pausedFromDate?.toString(),
    isArchived = isArchived,
    skipBehavior = skipBehavior.name,
    autoComplete = autoComplete,
    retainAboveTarget = retainAboveTarget,
    createdAtEpochMs = createdAtEpochMs,
    updatedAtEpochMs = updatedAtEpochMs
)

fun HabitScheduleVersionEntity.toDomain(): HabitScheduleVersion {
    val parsedDates = runCatching {
        mapperJson.decodeFromString<List<String>>(specificDatesJson).mapNotNull {
            runCatching { LocalDate.parse(it) }.getOrNull()
        }.toSet()
    }.getOrDefault(emptySet())
    return HabitScheduleVersion(
        id = id,
        habitId = habitId,
        effectiveFromDate = runCatching { LocalDate.parse(effectiveFromDateIso) }.getOrDefault(LocalDate.now()),
        scheduleType = runCatching { ScheduleType.valueOf(scheduleType) }.getOrDefault(ScheduleType.DAILY),
        weekdaysMask = weekdaysMask,
        weeklyTargetCount = weeklyTargetCount,
        intervalDays = intervalDays,
        specificDates = parsedDates,
        targetValueSnapshot = targetValueSnapshot
    )
}

fun HabitScheduleVersion.toEntity() = HabitScheduleVersionEntity(
    id = id,
    habitId = habitId,
    effectiveFromDateIso = effectiveFromDate.toString(),
    scheduleType = scheduleType.name,
    weekdaysMask = weekdaysMask,
    weeklyTargetCount = weeklyTargetCount,
    intervalDays = intervalDays,
    specificDatesJson = mapperJson.encodeToString(specificDates.map { it.toString() }),
    targetValueSnapshot = targetValueSnapshot
)

fun HabitRecordEntity.toDomain() = HabitRecord(
    id = id,
    habitId = habitId,
    date = runCatching { LocalDate.parse(dateIso) }.getOrDefault(LocalDate.now()),
    status = runCatching { HabitStatus.valueOf(status) }.getOrDefault(HabitStatus.PENDING),
    progressValue = progressValue,
    targetValueSnapshot = targetValueSnapshot,
    habitTypeSnapshot = runCatching { HabitType.valueOf(habitTypeSnapshot) }.getOrDefault(HabitType.YES_NO),
    note = note,
    completedAtEpochMs = completedAtEpochMs,
    updatedAtEpochMs = updatedAtEpochMs
)

fun HabitRecord.toEntity() = HabitRecordEntity(
    id = id,
    habitId = habitId,
    dateIso = date.toString(),
    status = status.name,
    progressValue = progressValue,
    targetValueSnapshot = targetValueSnapshot,
    habitTypeSnapshot = habitTypeSnapshot.name,
    note = note,
    completedAtEpochMs = completedAtEpochMs,
    updatedAtEpochMs = updatedAtEpochMs
)

fun HabitReminderEntity.toDomain() = HabitReminder(
    id = id,
    habitId = habitId,
    hour = hour,
    minute = minute,
    soundUri = soundUri,
    vibrate = vibrate,
    snoozeMinutes = snoozeMinutes,
    repeatCount = repeatCount,
    repeatIntervalMinutes = repeatIntervalMinutes,
    isAlarmStyle = isAlarmStyle,
    overrideQuietHours = overrideQuietHours,
    isEnabled = isEnabled,
    label = label,
    wallpaper = wallpaper,
    fadeInSeconds = fadeInSeconds,
    alarmVolume = alarmVolume
)

fun HabitReminder.toEntity() = HabitReminderEntity(
    id = id,
    habitId = habitId,
    hour = hour,
    minute = minute,
    soundUri = soundUri,
    vibrate = vibrate,
    snoozeMinutes = snoozeMinutes,
    repeatCount = repeatCount,
    repeatIntervalMinutes = repeatIntervalMinutes,
    isAlarmStyle = isAlarmStyle,
    overrideQuietHours = overrideQuietHours,
    isEnabled = isEnabled,
    label = label,
    wallpaper = wallpaper,
    fadeInSeconds = fadeInSeconds,
    alarmVolume = alarmVolume
)

fun JournalEntryEntity.toDomain() = JournalEntry(
    id = id,
    date = runCatching { LocalDate.parse(dateIso) }.getOrDefault(LocalDate.now()),
    content = content,
    mood = mood?.let { runCatching { JournalMood.valueOf(it) }.getOrNull() },
    tags = runCatching { mapperJson.decodeFromString<List<String>>(tagsJson) }.getOrDefault(emptyList()),
    photoPaths = runCatching { mapperJson.decodeFromString<List<String>>(photoPathsJson) }.getOrDefault(emptyList()),
    habitNotes = runCatching {
        mapperJson.decodeFromString<Map<String, String>>(habitNotesJson)
            .mapNotNull { (k, v) -> k.toLongOrNull()?.let { it to v } }
            .toMap()
    }.getOrDefault(emptyMap()),
    createdAtEpochMs = createdAtEpochMs,
    updatedAtEpochMs = updatedAtEpochMs
)

fun JournalEntry.toEntity() = JournalEntryEntity(
    id = id,
    dateIso = date.toString(),
    content = content,
    mood = mood?.name,
    tagsJson = mapperJson.encodeToString(tags),
    photoPathsJson = mapperJson.encodeToString(photoPaths),
    habitNotesJson = mapperJson.encodeToString(habitNotes.mapKeys { it.key.toString() }),
    createdAtEpochMs = createdAtEpochMs,
    updatedAtEpochMs = updatedAtEpochMs
)

fun AchievementEntity.toDomain() = Achievement(
    id = id,
    code = code,
    category = runCatching { AchievementCategory.valueOf(category) }.getOrDefault(AchievementCategory.SPECIAL),
    title = title,
    description = description,
    targetValue = targetValue,
    currentProgress = currentProgress,
    isUnlocked = isUnlocked,
    unlockedAtEpochMs = unlockedAtEpochMs,
    isCustom = isCustom,
    ruleJson = ruleJson
)

fun Achievement.toEntity() = AchievementEntity(
    id = id,
    code = code,
    category = category.name,
    title = title,
    description = description,
    targetValue = targetValue,
    currentProgress = currentProgress,
    isUnlocked = isUnlocked,
    unlockedAtEpochMs = unlockedAtEpochMs,
    isCustom = isCustom,
    ruleJson = ruleJson
)

fun PersonalChallengeEntity.toDomain() = PersonalChallenge(
    id = id,
    title = title,
    description = description,
    templateCode = templateCode,
    linkedHabitId = linkedHabitId,
    goalType = runCatching { ChallengeGoalType.valueOf(goalType) }.getOrDefault(ChallengeGoalType.TOTAL_COMPLETIONS),
    targetValue = targetValue,
    currentValue = currentValue,
    startDate = runCatching { LocalDate.parse(startDateIso) }.getOrDefault(LocalDate.now()),
    endDate = runCatching { LocalDate.parse(endDateIso) }.getOrDefault(LocalDate.now()),
    status = runCatching { ChallengeStatus.valueOf(status) }.getOrDefault(ChallengeStatus.ACTIVE),
    completedAtEpochMs = completedAtEpochMs
)

fun PersonalChallenge.toEntity() = PersonalChallengeEntity(
    id = id,
    title = title,
    description = description,
    templateCode = templateCode,
    linkedHabitId = linkedHabitId,
    goalType = goalType.name,
    targetValue = targetValue,
    currentValue = currentValue,
    startDateIso = startDate.toString(),
    endDateIso = endDate.toString(),
    status = status.name,
    completedAtEpochMs = completedAtEpochMs
)

fun SocialChallengeCacheEntity.toDomain() = SocialChallenge(
    serverId = serverId,
    inviteCode = inviteCode,
    title = title,
    description = description,
    isCreator = isCreator,
    encryptedCredential = creatorToken,
    myParticipantId = myParticipantId,
    membership = runCatching { SocialMembership.valueOf(membershipStatus) }.getOrDefault(SocialMembership.APPROVED),
    lastSubmittedDayIso = lastSubmittedDayIso,
    linkedHabitId = linkedHabitId,
    status = runCatching { ChallengeStatus.valueOf(status) }.getOrDefault(ChallengeStatus.ACTIVE),
    startDateIso = startDateIso,
    endDateIso = endDateIso,
    myProgressPercent = myProgressPercent,
    participants = runCatching {
        mapperJson.decodeFromString<List<SocialParticipant>>(participantsJson)
    }.getOrDefault(emptyList()),
    pendingJoinRequests = runCatching {
        mapperJson.decodeFromString<List<SocialJoinRequest>>(pendingJoinRequestsJson)
    }.getOrDefault(emptyList()),
    lastSyncedAtEpochMs = lastSyncedAtEpochMs
)

fun SocialChallenge.toEntity() = SocialChallengeCacheEntity(
    serverId = serverId,
    inviteCode = inviteCode,
    title = title,
    description = description,
    isCreator = isCreator,
    creatorToken = encryptedCredential,
    myParticipantId = myParticipantId,
    membershipStatus = membership.name,
    lastSubmittedDayIso = lastSubmittedDayIso,
    linkedHabitId = linkedHabitId,
    status = status.name,
    startDateIso = startDateIso,
    endDateIso = endDateIso,
    myProgressPercent = myProgressPercent,
    participantsJson = mapperJson.encodeToString(participants),
    pendingJoinRequestsJson = mapperJson.encodeToString(pendingJoinRequests),
    lastSyncedAtEpochMs = lastSyncedAtEpochMs
)
