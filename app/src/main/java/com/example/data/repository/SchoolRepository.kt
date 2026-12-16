package com.example.data.repository

import com.example.data.local.AppPreferences
import com.example.data.local.DeletedSlotsEntity
import com.example.data.local.LessonNoteEntity
import com.example.data.local.LocalJson
import com.example.data.local.SchoolDao
import com.example.data.local.SyncMetadataEntity
import com.example.data.local.TimetableSlotSnapshotEntity
import com.example.data.local.WeekSyncVersionEntity
import com.example.data.local.toEntity
import com.example.data.remote.FirestoreReadOnlyClient
import com.example.domain.lunar.VnDate
import com.example.domain.model.Assignment
import com.example.domain.model.CalendarEvent
import com.example.domain.model.SchoolClass
import com.example.domain.model.SchoolConfig
import com.example.domain.model.Subject
import com.example.domain.model.SyncMetadata
import com.example.domain.model.Teacher
import com.example.domain.model.TimetableCalculator
import com.example.domain.model.TimetableSlot
import com.example.domain.model.WeekInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

sealed interface LoginResult {
    data class Success(val teacher: Teacher) : LoginResult
    data class Error(val message: String) : LoginResult
}

data class SyncOutcome(
    val success: Boolean,
    val offlineFallback: Boolean = false,
    val message: String,
    val updatedSections: List<String> = emptyList()
)

class SchoolRepository(
    private val dao: SchoolDao,
    private val firestore: FirestoreReadOnlyClient,
    private val preferences: AppPreferences
) {
    private val syncMutex = Mutex()

    companion object {
        /**
         * Resolves the currently logged-in teacher from a teacher list.
         * Prefers exact (id + email) match, then email match, then id fallback.
         * This prevents a same-ID teacher from another campus or built-in fallback
         * from ever displaying a different email than the one the user logged in with.
         */
        fun resolveLoggedInTeacher(
            teachers: List<Teacher>,
            loggedInTeacherId: String?,
            loggedInEmail: String?
        ): Teacher? {
            val idNorm = loggedInTeacherId?.trim().orEmpty()
            val emailNorm = loggedInEmail?.trim().orEmpty()
            if (idNorm.isEmpty() && emailNorm.isEmpty()) return null

            if (idNorm.isNotEmpty() && emailNorm.isNotEmpty()) {
                teachers.firstOrNull {
                    it.id == idNorm && it.email.trim().equals(emailNorm, ignoreCase = true)
                }?.let { return it }
            }
            if (emailNorm.isNotEmpty()) {
                teachers.firstOrNull {
                    it.email.trim().equals(emailNorm, ignoreCase = true)
                }?.let { return it }
            }
            if (idNorm.isNotEmpty()) {
                return teachers.firstOrNull { it.id == idNorm }
            }
            return null
        }

        /**
         * Merges teacher lists in priority order (earliest list wins on duplicate teacher ID).
         * Prevents lower-priority campuses or fallbacks from overwriting a teacher's email/profile
         * when two campuses happen to share the same teacher ID (e.g. "gv-hung").
         */
        internal fun mergeTeachersByPriority(orderedLists: List<List<Teacher>>): List<Teacher> {
            val byId = LinkedHashMap<String, Teacher>()
            val seenEmails = HashSet<String>()
            for (list in orderedLists) {
                for (teacher in list) {
                    val id = teacher.id.trim()
                    if (id.isEmpty()) continue
                    val trimmedEmail = teacher.email.trim()
                    val normEmail = trimmedEmail.lowercase()
                    val existing = byId[id]
                    if (existing == null) {
                        byId[id] = teacher.copy(id = id, email = trimmedEmail)
                        if (normEmail.isNotEmpty()) {
                            seenEmails.add(normEmail)
                        }
                    } else if (existing.email.isBlank() && normEmail.isNotEmpty() && normEmail !in seenEmails) {
                        byId[id] = existing.copy(email = trimmedEmail)
                        seenEmails.add(normEmail)
                    }
                }
            }
            return byId.values.toList()
        }

        internal fun ensureBuiltInAdmins(teachers: List<Teacher>): List<Teacher> {
            val result = teachers.toMutableList()
            val builtIn = listOf(
                Teacher(
                    id = "gv-hung",
                    name = "Lê Huy Hùng",
                    shortName = "Hùng",
                    email = "lehuyhung.h2com@gmail.com",
                    department = "Quản trị hệ thống",
                    mainSubject = "Tin học",
                    accountRole = "admin",
                    isBGH = true
                ),
                Teacher(
                    id = "gv-ha",
                    name = "Quản trị viên (BGH)",
                    shortName = "Hà",
                    email = "ha1973lhl@gmail.com",
                    department = "Ban Giám hiệu",
                    mainSubject = "",
                    accountRole = "admin",
                    isBGH = true
                )
            )
            for (admin in builtIn) {
                val existsByEmail = result.any {
                    it.email.trim().equals(admin.email, ignoreCase = true)
                }
                if (!existsByEmail) {
                    // Never overwrite or collide with a real Firestore teacher that uses the same ID
                    // under a different email (e.g. gv-hung with huyhunglhl@gmail.com).
                    val idConflict = result.any { it.id == admin.id }
                    val safeAdmin = if (idConflict) {
                        admin.copy(id = "builtin-${admin.id}")
                    } else {
                        admin
                    }
                    result.add(safeAdmin)
                }
            }
            return result
        }
    }

    val schoolConfigFlow: Flow<SchoolConfig> = dao.observeSchoolConfig()
        .map { it?.toDomain() ?: SchoolConfig() }

    val teachersFlow: Flow<List<Teacher>> = dao.observeTeachers()
        .map { list -> list.map { it.toDomain() } }

    val classesFlow: Flow<List<SchoolClass>> = dao.observeClasses()
        .map { list -> list.map { it.toDomain() } }

    val subjectsFlow: Flow<List<Subject>> = dao.observeSubjects()
        .map { list -> list.map { it.toDomain() } }

    val assignmentsFlow: Flow<List<Assignment>> = dao.observeAssignments()
        .map { list -> list.map { it.toDomain() } }

    val weeksFlow: Flow<List<WeekInfo>> = dao.observeWeeks()
        .map { list -> list.map { it.toDomain() } }

    val deletedSlotKeysFlow: Flow<Set<String>> = dao.observeDeletedSlots()
        .map { it?.toKeySet() ?: emptySet() }

    val syncMetadataFlow: Flow<SyncMetadataEntity?> = dao.observeSyncMetadata()

    val lessonNotesFlow: Flow<Map<String, String>> = dao.observeLessonNotes()
        .map { list -> list.associate { it.noteKey to it.content } }

    val allSlotsFlow: Flow<List<TimetableSlot>> = dao.observeAllSlots()
        .map { list -> list.map { it.toDomain() } }

    val calendarEventsFlow: Flow<List<CalendarEvent>> = dao.observeCalendarEvents()
        .map { list -> list.map { it.toDomain() } }

    fun observeSlotsForWeek(week: Int): Flow<List<TimetableSlot>> =
        dao.observeSlotsForWeek(week).map { list -> list.map { it.toDomain() } }

    fun observeSlotsForWeeks(weeks: List<Int>): Flow<List<TimetableSlot>> =
        dao.observeSlotsForWeeks(weeks).map { list -> list.map { it.toDomain() } }

    fun observeSlotSnapshotForWeek(week: Int): Flow<List<TimetableSlot>> =
        dao.observeSlotSnapshotForWeek(week).map { it?.toDomainSlots().orEmpty() }

    suspend fun saveLessonNote(
        week: Int,
        day: String,
        period: Int,
        session: String,
        classId: String,
        content: String
    ) = withContext(Dispatchers.IO) {
        val key = LessonNoteEntity.buildKey(week, day, period, session, classId)
        val trimmed = content.trim()
        if (trimmed.isEmpty()) {
            dao.deleteLessonNote(key)
        } else {
            dao.upsertLessonNote(
                LessonNoteEntity(
                    noteKey = key,
                    week = week,
                    day = day,
                    period = period,
                    session = session,
                    classId = classId,
                    content = trimmed,
                    updatedAtMillis = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun deleteLessonNote(
        week: Int,
        day: String,
        period: Int,
        session: String,
        classId: String
    ) = withContext(Dispatchers.IO) {
        dao.deleteLessonNote(LessonNoteEntity.buildKey(week, day, period, session, classId))
    }

    suspend fun saveCalendarEvent(event: CalendarEvent) = withContext(Dispatchers.IO) {
        val trimmedTitle = event.title.trim()
        if (trimmedTitle.isEmpty()) return@withContext
        val toSave = event.copy(
            title = trimmedTitle,
            note = event.note.trim(),
            timeLabel = event.timeLabel.trim(),
            createdAtMillis = if (event.createdAtMillis > 0L) event.createdAtMillis else System.currentTimeMillis()
        )
        dao.upsertCalendarEvent(toSave.toEntity())
    }

    suspend fun deleteCalendarEvent(id: Long) = withContext(Dispatchers.IO) {
        dao.deleteCalendarEvent(id)
    }

    fun isFirebaseConfigured(): Boolean = firestore.isFirebaseConfigured()
    fun configuredProjectId(): String? = firestore.configuredProjectId()

    suspend fun setActiveCampus(campusId: String) = withContext(Dispatchers.IO) {
        firestore.setActiveCampus(campusId)
        preferences.setSelectedCampusId(campusId)
    }

    suspend fun fetchCampusFirebaseConfigs(): Map<String, com.example.domain.model.CampusFirebaseConfig> = withContext(Dispatchers.IO) {
        val configs = firestore.fetchCampusFirebaseConfigs()
        firestore.setCachedCampusConfigs(configs)
        configs
    }

    fun getCachedCampusConfigs(): Map<String, com.example.domain.model.CampusFirebaseConfig> =
        firestore.getCachedCampusConfigs()

    /**
     * Strict teacher login verification:
     * - Full email comparison (case-insensitive, trimmed).
     * - Exact password comparison (strictly case-sensitive!).
     * - Scans all campuses using explicit campusId (without mutating shared state) and preserves
     *   the matched teacher's exact email & campus without letting other campuses or fallbacks overwrite it.
     */
    suspend fun login(rawEmail: String, rawPassword: String): LoginResult = withContext(Dispatchers.IO) {
        var emailTrimmed = rawEmail.trim()
        while (emailTrimmed.contains("@gmail.com@gmail.com", ignoreCase = true)) {
            emailTrimmed = emailTrimmed.replace("@gmail.com@gmail.com", "@gmail.com", ignoreCase = true)
        }
        if (emailTrimmed.isEmpty() || !emailTrimmed.contains("@")) {
            return@withContext LoginResult.Error("Vui lòng nhập đầy đủ địa chỉ Email hợp lệ.")
        }
        if (rawPassword.isEmpty()) {
            return@withContext LoginResult.Error("Vui lòng nhập mật khẩu.")
        }

        // 1. Check local Room cache first for offline / quota-exceeded resilience
        val localTeachers = dao.getTeachers().map { it.toDomain() }
        val builtInWithLocal = ensureBuiltInAdmins(localTeachers)
        var matchedTeacher: Teacher? = builtInWithLocal.firstOrNull {
            it.email.trim().equals(emailTrimmed, ignoreCase = true)
        }
        var foundCampusId = firestore.getActiveCampusId().ifBlank { "main" }
        var matchedFromRemote = false

        // 2. If online and configured, ensure campus configs are loaded and scan all campuses
        //    using explicit campusId parameters (thread-safe, no shared activeCampusId mutation).
        if (firestore.isFirebaseConfigured()) {
            runCatching {
                val configs = firestore.fetchCampusFirebaseConfigs()
                firestore.setCachedCampusConfigs(configs)
            }

            val fetchedByCampus = LinkedHashMap<String, List<Teacher>>()
            for (cId in FirestoreReadOnlyClient.ALL_CAMPUS_IDS) {
                val teachers = runCatching {
                    if (cId == "main") {
                        firestore.fetchTeachers(campusId = cId)
                    } else {
                        withTimeoutOrNull(6_000L) {
                            firestore.fetchTeachers(campusId = cId)
                        }.orEmpty()
                    }
                }.getOrNull()

                if (!teachers.isNullOrEmpty()) {
                    fetchedByCampus[cId] = teachers
                    if (!matchedFromRemote) {
                        val found = teachers.firstOrNull {
                            it.email.trim().equals(emailTrimmed, ignoreCase = true)
                        }
                        if (found != null) {
                            matchedTeacher = found
                            foundCampusId = cId
                            matchedFromRemote = true
                        }
                    }
                }
            }

            // Re-check built-in admin accounts against merged remote teachers if not found directly
            if (!matchedFromRemote && fetchedByCampus.isNotEmpty()) {
                val remotePriorityLists = buildList {
                    fetchedByCampus["main"]?.let { add(it) }
                    fetchedByCampus.forEach { (cId, list) -> if (cId != "main") add(list) }
                }
                val remoteWithBuiltIn = ensureBuiltInAdmins(mergeTeachersByPriority(remotePriorityLists))
                val builtInMatch = remoteWithBuiltIn.firstOrNull {
                    it.email.trim().equals(emailTrimmed, ignoreCase = true)
                }
                if (builtInMatch != null) {
                    matchedTeacher = builtInMatch
                    foundCampusId = "main"
                }
            }

            // Persist merged teachers safely into Room:
            // - Prioritize matchedTeacher and foundCampusId FIRST, then "main", then other campuses.
            // - If "main" failed to fetch (e.g. network/quota error), keep localTeachers merged
            //   so we never wipe cached teacher accounts on a partial failure.
            if (fetchedByCampus.isNotEmpty()) {
                val orderedLists = buildList {
                    matchedTeacher?.let { add(listOf(it)) }
                    fetchedByCampus[foundCampusId]?.let { add(it) }
                    if (foundCampusId != "main") {
                        fetchedByCampus["main"]?.let { add(it) }
                    }
                    fetchedByCampus.forEach { (cId, list) ->
                        if (cId != foundCampusId && cId != "main") add(list)
                    }
                    if (!fetchedByCampus.containsKey("main")) {
                        add(localTeachers)
                    }
                }
                val merged = ensureBuiltInAdmins(mergeTeachersByPriority(orderedLists))
                dao.replaceTeachers(merged.map { it.toEntity() })
            }
        }

        val finalTeacher = matchedTeacher ?: return@withContext LoginResult.Error(
            "Email \"$emailTrimmed\" không tồn tại trong danh sách giáo viên Trường THCS Lê Hữu Lập."
        )

        val adminDocPassword = if (finalTeacher.isAdminOrBgh) {
            runCatching { firestore.fetchAdminPassword(campusId = foundCampusId) }.getOrNull()
                ?: FirestoreReadOnlyClient.DEFAULT_ADMIN_PASSWORD
        } else {
            FirestoreReadOnlyClient.DEFAULT_TEACHER_PASSWORD
        }

        val isValidPassword = verifyPassword(
            teacher = finalTeacher,
            inputPassword = rawPassword,
            adminDocPassword = adminDocPassword
        )

        if (!isValidPassword) {
            return@withContext LoginResult.Error(
                "Mật khẩu không chính xác. Lưu ý mật khẩu phân biệt chữ hoa và chữ thường."
            )
        }

        // Activate foundCampusId on BOTH Firestore client and DataStore BEFORE syncing
        firestore.setActiveCampus(foundCampusId)
        preferences.setSelectedCampusId(foundCampusId)
        preferences.saveLoginSession(finalTeacher.id, finalTeacher.email.trim())

        // Guarantee finalTeacher is present with its exact email in Room immediately (even offline)
        val currentCached = dao.getTeachers().map { it.toDomain() }
        val ensured = ensureBuiltInAdmins(
            mergeTeachersByPriority(listOf(listOf(finalTeacher), currentCached))
        )
        dao.replaceTeachers(ensured.map { it.toEntity() })

        runCatching { syncIncremental(targetWeek = null, force = false) }

        LoginResult.Success(finalTeacher)
    }

    private fun verifyPassword(
        teacher: Teacher,
        inputPassword: String,
        adminDocPassword: String
    ): Boolean {
        val personalPassword = teacher.password
        return if (!personalPassword.isNullOrEmpty()) {
            inputPassword == personalPassword ||
                (teacher.isAdminOrBgh && inputPassword == adminDocPassword)
        } else {
            if (teacher.isAdminOrBgh) {
                inputPassword == adminDocPassword ||
                    inputPassword == FirestoreReadOnlyClient.DEFAULT_TEACHER_PASSWORD
            } else {
                inputPassword == FirestoreReadOnlyClient.DEFAULT_TEACHER_PASSWORD
            }
        }
    }

    suspend fun logout() {
        preferences.clearLoginSession()
    }

    /**
     * Quota-saving Local-First Incremental Sync:
     * 1. Reads ONLY 1 document: `cai_dat_he_thong/sync_metadata`.
     * 2. Compares version counters against local Room metadata.
     * 3. Fetches ONLY sections whose version changed (or are empty locally).
     * 4. Fetches `timetables` strictly with `whereEqualTo("week", weekToLoad)` / `whereIn`.
     * 5. Gracefully falls back to local Room cache if offline or quota exceeded.
     */
    suspend fun syncIncremental(
        targetWeek: Int? = null,
        force: Boolean = false
    ): SyncOutcome = withContext(Dispatchers.IO) {
        if (!firestore.isFirebaseConfigured()) {
            return@withContext SyncOutcome(
                success = false,
                offlineFallback = true,
                message = "Chưa có google-services.json — đang dùng dữ liệu cục bộ."
            )
        }

        syncMutex.withLock {
            return@withLock try {
                val activeCampus = firestore.getActiveCampusId().ifBlank { "main" }
                runCatching {
                    val campusConfigs = firestore.fetchCampusFirebaseConfigs()
                    firestore.setCachedCampusConfigs(campusConfigs)
                }
                val remoteMeta: SyncMetadata = firestore.fetchSyncMetadata(campusId = activeCampus)
                val localMeta: SyncMetadataEntity? = dao.getSyncMetadata()
                val updatedSections = mutableListOf<String>()

                val hasLocalCatalog = dao.getSchoolConfig() != null &&
                    dao.getTeachers().isNotEmpty() &&
                    dao.getSubjects().isNotEmpty() &&
                    dao.getClasses().isNotEmpty()

                if (force || localMeta == null || !hasLocalCatalog || remoteMeta.catalogVersion != localMeta.catalogVersion) {
                    val schoolConfig = firestore.fetchSchoolConfig(campusId = activeCampus)
                    val activeTeachers = firestore.fetchTeachers(campusId = activeCampus)
                    val mainTeachers = if (activeCampus != "main") {
                        runCatching { firestore.fetchTeachers(campusId = "main") }.getOrDefault(emptyList())
                    } else {
                        emptyList()
                    }
                    val classes = firestore.fetchClasses(campusId = activeCampus)
                    val subjects = firestore.fetchSubjects(campusId = activeCampus)

                    dao.upsertSchoolConfig(schoolConfig.toEntity())

                    // Only replace teachers when remote actually returned records, and always preserve
                    // the currently logged-in teacher's exact email so switching campuses or partial
                    // syncs never swap the active account to a fallback/built-in email.
                    if (activeTeachers.isNotEmpty() || mainTeachers.isNotEmpty()) {
                        val prefs = preferences.getSnapshot()
                        val existingLocalTeachers = dao.getTeachers().map { it.toDomain() }
                        val loggedInEmail = prefs.loggedInEmail?.trim().orEmpty()
                        val freshLoggedIn = if (loggedInEmail.isNotEmpty()) {
                            activeTeachers.firstOrNull { it.email.trim().equals(loggedInEmail, ignoreCase = true) }
                                ?: mainTeachers.firstOrNull { it.email.trim().equals(loggedInEmail, ignoreCase = true) }
                        } else null
                        val preservedLoggedIn = freshLoggedIn ?: resolveLoggedInTeacher(
                            teachers = existingLocalTeachers,
                            loggedInTeacherId = prefs.loggedInTeacherId,
                            loggedInEmail = prefs.loggedInEmail
                        )

                        val orderedLists = buildList {
                            preservedLoggedIn?.let { add(listOf(it)) }
                            if (activeTeachers.isNotEmpty()) add(activeTeachers)
                            if (mainTeachers.isNotEmpty()) add(mainTeachers)
                        }
                        val mergedTeachers = ensureBuiltInAdmins(mergeTeachersByPriority(orderedLists))
                        dao.replaceTeachers(mergedTeachers.map { it.toEntity() })
                    }

                    dao.replaceClasses(classes.map { it.toEntity() })
                    dao.replaceSubjects(subjects.map { it.toEntity() })
                    updatedSections.add("Danh mục")
                }

                val hasLocalAssignments = dao.getAssignments().isNotEmpty()
                if (force || localMeta == null || !hasLocalAssignments || remoteMeta.assignmentsVersion != localMeta.assignmentsVersion) {
                    val assignments = firestore.fetchAssignments(campusId = activeCampus)
                    dao.replaceAssignments(assignments.map { it.toEntity() })
                    updatedSections.add("Phân công")
                }

                val hasLocalWeeks = dao.getWeeks().isNotEmpty()
                if (force || localMeta == null || !hasLocalWeeks || remoteMeta.weeksVersion != localMeta.weeksVersion) {
                    val weeks = firestore.fetchWeeksConfig(campusId = activeCampus)
                    if (weeks.isNotEmpty()) {
                        dao.replaceWeeks(weeks.map { it.toEntity() })
                    }
                    updatedSections.add("Cấu hình tuần")
                }

                if (force || localMeta == null || remoteMeta.deletedSlotsVersion != localMeta.deletedSlotsVersion) {
                    val deletedKeys = firestore.fetchDeletedSlotKeys(campusId = activeCampus)
                    dao.upsertDeletedSlots(
                        DeletedSlotsEntity(
                            id = 1,
                            keysJson = LocalJson.stringListToJson(deletedKeys)
                        )
                    )
                    updatedSections.add("Tiết đã xóa")
                }

                val schoolConfig = dao.getSchoolConfig()?.toDomain() ?: SchoolConfig()
                val weeks = dao.getWeeks().map { it.toDomain() }
                val weekToSync = targetWeek ?: TimetableCalculator.calculateCurrentWeek(
                    today = VnDate.today(),
                    schoolConfig = schoolConfig,
                    weeks = weeks
                )

                val cycle = TimetableCalculator.getAfternoonMonthCycle(weekToSync)
                val weeksToFetch = cycle.weeks.filter { wk ->
                    val localWeekVersion = dao.getWeekSyncVersion(wk)
                    force || localWeekVersion == null || localWeekVersion.slotsVersion != remoteMeta.slotsVersion
                }

                if (weeksToFetch.isNotEmpty()) {
                    val allFetchedSlots = mutableListOf<TimetableSlot>()

                    for (cId in FirestoreReadOnlyClient.ALL_CAMPUS_IDS) {
                        val slots = runCatching {
                            if (cId == "main") {
                                firestore.fetchTimetablesForWeeks(weeksToFetch, campusId = cId)
                            } else {
                                withTimeoutOrNull(8_000L) {
                                    firestore.fetchTimetablesForWeeks(weeksToFetch, campusId = cId)
                                }.orEmpty()
                            }
                        }.getOrDefault(emptyList())
                        val tagged = slots.map { s -> if (s.campusId.isBlank()) s.copy(campusId = cId) else s }
                        allFetchedSlots.addAll(tagged)
                    }

                    val fetchedByWeek = allFetchedSlots.groupBy { it.week }
                    val nowMillis = System.currentTimeMillis()

                    for (wk in weeksToFetch) {
                        val previousLocalSlots = dao.getSlotsForWeek(wk).map { it.toDomain() }
                        val weekSlots = fetchedByWeek[wk].orEmpty()
                        if (previousLocalSlots.isNotEmpty() && previousLocalSlots.toSet() != weekSlots.toSet()) {
                            dao.upsertSlotSnapshot(
                                TimetableSlotSnapshotEntity(
                                    week = wk,
                                    slotsJson = LocalJson.slotsToJson(previousLocalSlots),
                                    savedAtMillis = nowMillis
                                )
                            )
                        }
                        dao.replaceSlotsForWeek(wk, weekSlots.map { it.toEntity() })
                        dao.upsertWeekSyncVersion(
                            WeekSyncVersionEntity(
                                weekNumber = wk,
                                slotsVersion = remoteMeta.slotsVersion,
                                syncedAtMillis = nowMillis
                            )
                        )
                    }
                    updatedSections.add("TKB Đa Phân Hiệu (Tuần ${weeksToFetch.joinToString(", ")})")
                }

                dao.upsertSyncMetadata(
                    SyncMetadataEntity(
                        id = 1,
                        slotsVersion = remoteMeta.slotsVersion,
                        assignmentsVersion = remoteMeta.assignmentsVersion,
                        catalogVersion = remoteMeta.catalogVersion,
                        weeksVersion = remoteMeta.weeksVersion,
                        constraintsVersion = remoteMeta.constraintsVersion,
                        deletedSlotsVersion = remoteMeta.deletedSlotsVersion,
                        updatedAt = remoteMeta.updatedAt,
                        lastSyncedAtMillis = System.currentTimeMillis()
                    )
                )

                val summary = if (updatedSections.isEmpty()) {
                    "Dữ liệu đã mới nhất (chỉ đọc 1 tài liệu kiểm tra phiên bản)."
                } else {
                    "Đã đồng bộ: ${updatedSections.joinToString(", ")}."
                }
                SyncOutcome(success = true, message = summary, updatedSections = updatedSections)
            } catch (e: Exception) {
                SyncOutcome(
                    success = false,
                    offlineFallback = true,
                    message = "Không thể kết nối Firestore — đang hiển thị dữ liệu lưu trên máy."
                )
            }
        }
    }

    /**
     * Loads a specific week and its 4-week monthly cycle on-demand if not yet cached for the latest slotsVersion.
     */
    suspend fun ensureWeekLoaded(weekNumber: Int): SyncOutcome = withContext(Dispatchers.IO) {
        val localMeta = dao.getSyncMetadata()
        val cycle = TimetableCalculator.getAfternoonMonthCycle(weekNumber)
        val allCycleCached = localMeta != null && cycle.weeks.all { wk ->
            val weekSync = dao.getWeekSyncVersion(wk)
            weekSync != null && weekSync.slotsVersion == localMeta.slotsVersion
        }
        if (allCycleCached) {
            return@withContext SyncOutcome(
                success = true,
                message = "Đã có sẵn Tuần $weekNumber (Tháng ${cycle.month}) trong bộ nhớ máy."
            )
        }
        return@withContext syncIncremental(targetWeek = weekNumber, force = false)
    }

    /**
     * Synchronous-friendly local Room snapshot for Widgets & Alarm Notification Receivers.
     */
    suspend fun getLocalSnapshotForWeek(weekNumber: Int? = null): LocalSchoolSnapshot = withContext(Dispatchers.IO) {
        val config = dao.getSchoolConfig()?.toDomain() ?: SchoolConfig()
        val weeks = dao.getWeeks().map { it.toDomain() }
        val resolvedWeek = weekNumber ?: TimetableCalculator.calculateCurrentWeek(
            today = VnDate.today(),
            schoolConfig = config,
            weeks = weeks
        )
        val teachers = dao.getTeachers().map { it.toDomain() }
        val classes = dao.getClasses().map { it.toDomain() }
        val subjects = dao.getSubjects().map { it.toDomain() }
        val assignments = dao.getAssignments().map { it.toDomain() }
        val slots = dao.getSlotsForWeek(resolvedWeek).map { it.toDomain() }
        val deletedKeys = dao.getDeletedSlots()?.toKeySet() ?: emptySet()
        val lessonNotes = dao.getAllLessonNotes().associate { it.noteKey to it.content }
        val prefs = preferences.getSnapshot()
        val loggedInTeacher = resolveLoggedInTeacher(
            teachers = teachers,
            loggedInTeacherId = prefs.loggedInTeacherId,
            loggedInEmail = prefs.loggedInEmail
        )

        LocalSchoolSnapshot(
            weekNumber = resolvedWeek,
            schoolConfig = config,
            weeks = weeks,
            teachers = teachers,
            classes = classes,
            subjects = subjects,
            assignments = assignments,
            slots = slots,
            deletedSlotKeys = deletedKeys,
            lessonNotes = lessonNotes,
            loggedInTeacher = loggedInTeacher,
            preferences = prefs
        )
    }
}

data class LocalSchoolSnapshot(
    val weekNumber: Int,
    val schoolConfig: SchoolConfig,
    val weeks: List<WeekInfo>,
    val teachers: List<Teacher>,
    val classes: List<SchoolClass>,
    val subjects: List<Subject>,
    val assignments: List<Assignment>,
    val slots: List<TimetableSlot>,
    val deletedSlotKeys: Set<String>,
    val lessonNotes: Map<String, String> = emptyMap(),
    val loggedInTeacher: Teacher?,
    val preferences: com.example.data.local.UserPreferencesState
)
