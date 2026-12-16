package com.example.data.remote

import android.content.Context
import com.example.domain.model.Assignment
import com.example.domain.model.CampusFirebaseConfig
import com.example.domain.model.SchoolClass
import com.example.domain.model.SchoolConfig
import com.example.domain.model.SchoolConstraintsConfig
import com.example.domain.model.Subject
import com.example.domain.model.SyncMetadata
import com.example.domain.model.Teacher
import com.example.domain.model.TimeConfig
import com.example.domain.model.TimetableSlot
import com.example.domain.model.WeekInfo
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.tasks.await

/**
 * STRICTLY READ-ONLY Firestore client supporting multi-campus dynamic Firebase initialization.
 * SAFETY INVARIANT: This class ONLY calls `.get()`. It NEVER calls `.set()`, `.update()`,
 * `.delete()`, or `.add()` on any Firestore document or collection.
 */
class FirestoreReadOnlyClient(private val context: Context) {

    companion object {
        const val EXPECTED_PROJECT_ID = "tkbthcslhl-2026"
        const val DEFAULT_ADMIN_PASSWORD = "Admin@123"
        const val DEFAULT_TEACHER_PASSWORD = "Lhl@2026"
        val ALL_CAMPUS_IDS = listOf("main", "campus-2", "campus-3", "campus-4", "campus-5", "campus-6")
    }

    @Volatile
    private var activeCampusId: String = "main"
    private val campusConfigsMap = ConcurrentHashMap<String, CampusFirebaseConfig>()

    fun setActiveCampus(campusId: String) {
        activeCampusId = campusId.ifBlank { "main" }
    }

    fun getActiveCampusId(): String = activeCampusId

    fun setCachedCampusConfigs(configs: Map<String, CampusFirebaseConfig>) {
        // Update atomically without clearing the map while concurrent readers scan campuses
        for ((key, value) in configs) {
            campusConfigsMap[key] = value
        }
        val staleKeys = campusConfigsMap.keys.filter { it !in configs }
        for (stale in staleKeys) {
            campusConfigsMap.remove(stale)
        }
    }

    fun getCachedCampusConfigs(): Map<String, CampusFirebaseConfig> = campusConfigsMap.toMap()

    /**
     * Always resolves the `[DEFAULT]` FirebaseApp explicitly by name.
     * NEVER use `FirebaseApp.getApps(context).firstOrNull()` because `FirebaseApp.INSTANCES`
     * is backed by an `ArrayMap` sorted by name hashCode, so initializing a secondary campus
     * app can displace `[DEFAULT]` from index 0 and silently redirect `"main"` reads to a
     * secondary campus project.
     */
    private fun getDefaultFirebaseApp(): FirebaseApp? {
        return runCatching {
            FirebaseApp.getApps(context).firstOrNull { it.name == FirebaseApp.DEFAULT_APP_NAME }
                ?: FirebaseApp.initializeApp(context)
        }.getOrNull()
    }

    fun isFirebaseConfigured(): Boolean {
        return getDefaultFirebaseApp() != null
    }

    fun configuredProjectId(): String? {
        return runCatching {
            getDefaultFirebaseApp()?.options?.projectId
        }.getOrNull()
    }

    private fun getFirestoreOrNull(campusId: String = activeCampusId): FirebaseFirestore? {
        val normalizedCampus = campusId.ifBlank { "main" }
        return runCatching {
            val mainApp = getDefaultFirebaseApp() ?: return null
            if (normalizedCampus == "main") {
                FirebaseFirestore.getInstance(mainApp)
            } else {
                val config = campusConfigsMap[normalizedCampus]
                    ?: defaultFallbackConfigs()[normalizedCampus]
                    ?: return null
                val dbId = config.firestoreDatabaseId.ifBlank { "(default)" }
                val isSameProject = config.projectId == mainApp.options.projectId &&
                    (config.apiKey.isBlank() || config.apiKey == mainApp.options.apiKey)
                val app = if (isSameProject) {
                    mainApp
                } else {
                    val appName = "campus_${normalizedCampus.replace(Regex("[^a-zA-Z0-9_]"), "_")}"
                    FirebaseApp.getApps(context).firstOrNull { it.name == appName }
                        ?: run {
                            val options = FirebaseOptions.Builder()
                                .setApiKey(config.apiKey)
                                .setApplicationId(config.appId)
                                .setProjectId(config.projectId)
                                .setStorageBucket(config.storageBucket)
                                .build()
                            FirebaseApp.initializeApp(context, options, appName)
                        }
                }
                if (dbId != "(default)") {
                    FirebaseFirestore.getInstance(app, dbId)
                } else {
                    FirebaseFirestore.getInstance(app)
                }
            }
        }.getOrNull()
    }

    private fun requireFirestore(campusId: String = activeCampusId): FirebaseFirestore {
        val normalizedCampus = campusId.ifBlank { "main" }
        return getFirestoreOrNull(normalizedCampus)
            ?: throw IllegalStateException(
                "Phân hiệu $normalizedCampus chưa được cấu hình hoặc chưa kích hoạt dữ liệu trên Cloud."
            )
    }

    suspend fun fetchCampusFirebaseConfigs(): Map<String, CampusFirebaseConfig> {
        return runCatching {
            val mainApp = getDefaultFirebaseApp() ?: return defaultFallbackConfigs()
            val mainDb = FirebaseFirestore.getInstance(mainApp)
            val doc = runCatching {
                mainDb.collection("cai_dat_he_thong")
                    .document("campus_firebase_configs")
                    .get()
                    .await()
            }.getOrNull()

            val result = mutableMapOf<String, CampusFirebaseConfig>()
            if (doc != null && doc.exists()) {
                for ((key, value) in doc.data.orEmpty()) {
                    val map = value as? Map<*, *> ?: continue
                    val apiKey = map["apiKey"] as? String ?: continue
                    val projectId = map["projectId"] as? String ?: continue
                    val appId = map["appId"] as? String ?: continue
                    val authDomain = map["authDomain"] as? String ?: ""
                    val storageBucket = map["storageBucket"] as? String ?: ""
                    val messagingSenderId = map["messagingSenderId"] as? String ?: ""
                    val dbId = map["firestoreDatabaseId"] as? String ?: "(default)"

                    if (apiKey.isNotBlank() && projectId.isNotBlank()) {
                        result[key] = CampusFirebaseConfig(
                            apiKey = apiKey,
                            authDomain = authDomain,
                            projectId = projectId,
                            storageBucket = storageBucket,
                            messagingSenderId = messagingSenderId,
                            appId = appId,
                            firestoreDatabaseId = dbId
                        )
                    }
                }
            }

            // Ensure standard campuses (campus-2 to campus-6) always have fallback config
            val mainOptions = mainApp.options
            for (campusId in listOf("campus-2", "campus-3", "campus-4", "campus-5", "campus-6")) {
                if (!result.containsKey(campusId)) {
                    result[campusId] = CampusFirebaseConfig(
                        apiKey = mainOptions.apiKey ?: "",
                        authDomain = mainOptions.applicationId ?: "",
                        projectId = mainOptions.projectId ?: EXPECTED_PROJECT_ID,
                        storageBucket = mainOptions.storageBucket ?: "",
                        messagingSenderId = "",
                        appId = mainOptions.applicationId ?: "",
                        firestoreDatabaseId = campusId
                    )
                }
            }
            result
        }.getOrElse { defaultFallbackConfigs() }
    }

    private fun defaultFallbackConfigs(): Map<String, CampusFirebaseConfig> {
        val mainApp = getDefaultFirebaseApp()
        val apiKey = mainApp?.options?.apiKey ?: ""
        val appId = mainApp?.options?.applicationId ?: ""
        val projectId = mainApp?.options?.projectId ?: EXPECTED_PROJECT_ID
        val storageBucket = mainApp?.options?.storageBucket ?: ""

        val map = mutableMapOf<String, CampusFirebaseConfig>()
        for (campusId in listOf("campus-2", "campus-3", "campus-4", "campus-5", "campus-6")) {
            map[campusId] = CampusFirebaseConfig(
                apiKey = apiKey,
                authDomain = appId,
                projectId = projectId,
                storageBucket = storageBucket,
                messagingSenderId = "",
                appId = appId,
                firestoreDatabaseId = campusId
            )
        }
        return map
    }

    suspend fun fetchConstraintsConfig(campusId: String = activeCampusId): SchoolConstraintsConfig {
        val doc = runCatching {
            requireFirestore(campusId)
                .collection("cai_dat_he_thong")
                .document("constraints_config")
                .get()
                .await()
        }.getOrNull()

        if (doc == null || !doc.exists()) return SchoolConstraintsConfig()

        val scheduleMode = doc.getString("scheduleMode")?.takeIf { it.isNotBlank() } ?: "1-session"
        val maxMorning = (doc.get("maxMorningPeriodsPerSession") as? Number)?.toInt()
            ?: (doc.get("maxMorningPeriods") as? Number)?.toInt()
            ?: if (scheduleMode == "2-sessions") 4 else 5
        val maxAfternoon = (doc.get("maxAfternoonPeriodsPerSession") as? Number)?.toInt()
            ?: (doc.get("maxAfternoonPeriods") as? Number)?.toInt()
            ?: 3
        val maxTotal = (doc.get("maxTotalPeriodsPerDay") as? Number)?.toInt() ?: 8

        return SchoolConstraintsConfig(
            scheduleMode = scheduleMode,
            maxMorningPeriods = maxMorning,
            maxAfternoonPeriods = maxAfternoon,
            maxTotalPeriodsPerDay = maxTotal
        )
    }

    /** Single-read check against `cai_dat_he_thong/sync_metadata` */
    suspend fun fetchSyncMetadata(campusId: String = activeCampusId): SyncMetadata {
        val doc = requireFirestore(campusId)
            .collection("cai_dat_he_thong")
            .document("sync_metadata")
            .get(Source.SERVER)
            .await()

        if (!doc.exists()) return SyncMetadata()
        return SyncMetadata(
            slotsVersion = doc.getLong("slotsVersion") ?: 0L,
            assignmentsVersion = doc.getLong("assignmentsVersion") ?: 0L,
            catalogVersion = doc.getLong("catalogVersion") ?: 0L,
            weeksVersion = doc.getLong("weeksVersion") ?: 0L,
            constraintsVersion = doc.getLong("constraintsVersion") ?: 0L,
            deletedSlotsVersion = doc.getLong("deletedSlotsVersion") ?: 0L,
            updatedAt = doc.getString("updatedAt").orEmpty()
        )
    }

    /** Read-only fetch of `cai_dat_he_thong/tai_khoan_admin` password field */
    suspend fun fetchAdminPassword(campusId: String = activeCampusId): String {
        val doc = runCatching {
            requireFirestore(campusId)
                .collection("cai_dat_he_thong")
                .document("tai_khoan_admin")
                .get()
                .await()
        }.getOrNull()
        val raw = doc?.getString("password")
        return if (raw.isNullOrEmpty()) DEFAULT_ADMIN_PASSWORD else raw
    }

    /** Read-only fetch of `schools/thcs_lehuulap` */
    suspend fun fetchSchoolConfig(campusId: String = activeCampusId): SchoolConfig {
        val doc = requireFirestore(campusId)
            .collection("schools")
            .document("thcs_lehuulap")
            .get()
            .await()

        val constraints = fetchConstraintsConfig(campusId)

        if (!doc.exists()) return SchoolConfig(constraints = constraints)

        val name = doc.getString("name")?.takeIf { it.isNotBlank() } ?: "Trường THCS Lê Hữu Lập"
        val academicYear = doc.getString("academicYear")?.takeIf { it.isNotBlank() } ?: "2026 - 2027"
        val startDate = doc.getString("startDate")?.takeIf { it.isNotBlank() }
            ?: doc.getString("yearStartDate")?.takeIf { it.isNotBlank() }
            ?: "2026-09-07"

        val tcMap = doc.get("timeConfig") as? Map<*, *>
        val timeConfig = TimeConfig(
            morningStart = (tcMap?.get("morningStart") as? String)?.takeIf { it.isNotBlank() } ?: "07:15",
            afternoonStart = (tcMap?.get("afternoonStart") as? String)?.takeIf { it.isNotBlank() } ?: "14:00",
            periodDuration = (tcMap?.get("periodDuration") as? Number)?.toInt() ?: 45,
            recessDuration = (tcMap?.get("recessDuration") as? Number)?.toInt() ?: 10,
            transitionDuration = (tcMap?.get("transitionDuration") as? Number)?.toInt() ?: 0
        )

        val schoolScheduleMode = doc.getString("scheduleMode")?.takeIf { it.isNotBlank() }
        val finalConstraints = if (schoolScheduleMode != null) {
            constraints.copy(scheduleMode = schoolScheduleMode)
        } else {
            constraints
        }

        return SchoolConfig(
            name = name,
            academicYear = academicYear,
            startDate = startDate,
            timeConfig = timeConfig,
            constraints = finalConstraints
        )
    }

    /** Read-only fetch of `teachers` collection */
    suspend fun fetchTeachers(campusId: String = activeCampusId): List<Teacher> {
        val snap = requireFirestore(campusId).collection("teachers").get().await()
        return snap.documents.map { doc ->
            val rawEmail = doc.getString("email")?.takeIf { it.isNotBlank() }
                ?: doc.getString("Email")?.takeIf { it.isNotBlank() }
                ?: doc.getString("accountEmail")?.takeIf { it.isNotBlank() }
                ?: ""
            Teacher(
                id = doc.getString("id")?.takeIf { it.isNotBlank() } ?: doc.id,
                name = doc.getString("name").orEmpty(),
                shortName = doc.getString("shortName").orEmpty(),
                email = rawEmail.trim(),
                department = doc.getString("department").orEmpty(),
                mainSubject = doc.getString("mainSubject").orEmpty(),
                homeroomClass = doc.getString("homeroomClass")?.takeIf { it.isNotBlank() },
                accountRole = doc.getString("accountRole")?.takeIf { it.isNotBlank() },
                isBGH = doc.getBoolean("isBGH") ?: false,
                password = doc.getString("password")
            )
        }
    }

    /** Read-only fetch of `classes` collection */
    suspend fun fetchClasses(campusId: String = activeCampusId): List<SchoolClass> {
        val snap = requireFirestore(campusId).collection("classes").get().await()
        return snap.documents.map { doc ->
            SchoolClass(
                id = doc.getString("id")?.takeIf { it.isNotBlank() } ?: doc.id,
                name = doc.getString("name")?.takeIf { it.isNotBlank() } ?: doc.id,
                grade = (doc.get("grade") as? Number)?.toInt() ?: 6,
                homeroomTeacherId = doc.getString("homeroomTeacherId").orEmpty(),
                room = doc.getString("room").orEmpty(),
                campusId = doc.getString("campusId").orEmpty()
            )
        }
    }

    /** Read-only fetch of `subjects` collection */
    suspend fun fetchSubjects(campusId: String = activeCampusId): List<Subject> {
        val snap = requireFirestore(campusId).collection("subjects").get().await()
        return snap.documents.map { doc ->
            val rawOverride = doc.get("afternoonTeacherOverride") as? Map<*, *>
            val overrideMap = rawOverride?.entries
                ?.mapNotNull { (k, v) ->
                    val key = k as? String
                    val value = v as? String
                    if (!key.isNullOrBlank() && !value.isNullOrBlank()) key to value else null
                }
                ?.toMap()
                .orEmpty()

            Subject(
                id = doc.getString("id")?.takeIf { it.isNotBlank() } ?: doc.id,
                name = doc.getString("name").orEmpty(),
                code = doc.getString("code").orEmpty(),
                afternoonTeacherOverride = overrideMap
            )
        }
    }

    /** Read-only fetch of `assignments` collection */
    suspend fun fetchAssignments(campusId: String = activeCampusId): List<Assignment> {
        val snap = requireFirestore(campusId).collection("assignments").get().await()
        return snap.documents.map { doc ->
            Assignment(
                id = doc.getString("id")?.takeIf { it.isNotBlank() } ?: doc.id,
                teacherId = doc.getString("teacherId").orEmpty(),
                subjectId = doc.getString("subjectId").orEmpty(),
                classId = doc.getString("classId").orEmpty(),
                periodsPerWeek = (doc.get("periodsPerWeek") as? Number)?.toInt() ?: 0,
                session = doc.getString("session")?.takeIf { it.isNotBlank() }
            )
        }
    }

    /** Read-only filtered query of `timetables` for ONE specific week only (`whereEqualTo("week", weekNumber)`) */
    suspend fun fetchTimetablesForWeek(
        weekNumber: Int,
        campusId: String = activeCampusId
    ): List<TimetableSlot> {
        val normalizedCampus = campusId.ifBlank { "main" }
        val snap = requireFirestore(normalizedCampus)
            .collection("timetables")
            .whereEqualTo("week", weekNumber)
            .get()
            .await()

        return snap.documents.map { doc ->
            parseTimetableSlotDoc(doc, defaultWeek = weekNumber, defaultCampusId = normalizedCampus)
        }
    }

    /** Read-only filtered query of `timetables` for a 4-week monthly cycle using `whereIn("week", weeks)` */
    suspend fun fetchTimetablesForWeeks(
        weekNumbers: List<Int>,
        campusId: String = activeCampusId
    ): List<TimetableSlot> {
        val distinctWeeks = weekNumbers.distinct().take(10)
        if (distinctWeeks.isEmpty()) return emptyList()
        if (distinctWeeks.size == 1) return fetchTimetablesForWeek(distinctWeeks.first(), campusId)

        val normalizedCampus = campusId.ifBlank { "main" }
        val snap = requireFirestore(normalizedCampus)
            .collection("timetables")
            .whereIn("week", distinctWeeks)
            .get()
            .await()

        val fallbackWeek = distinctWeeks.first()
        return snap.documents.map { doc ->
            parseTimetableSlotDoc(doc, defaultWeek = fallbackWeek, defaultCampusId = normalizedCampus)
        }
    }

    private fun parseTimetableSlotDoc(
        doc: com.google.firebase.firestore.DocumentSnapshot,
        defaultWeek: Int,
        defaultCampusId: String
    ): TimetableSlot {
        val rawSession = doc.getString("session")
        val normalizedSession = if (rawSession == "afternoon") "afternoon" else "morning"
        val rawActual = (doc.get("actualPeriod") as? Number)?.toInt()
            ?: (doc.get("actualPeriod") as? String)?.toIntOrNull()
        return TimetableSlot(
            id = doc.getString("id")?.takeIf { it.isNotBlank() } ?: doc.id,
            week = (doc.get("week") as? Number)?.toInt() ?: defaultWeek,
            classId = doc.getString("classId").orEmpty(),
            day = doc.getString("day").orEmpty(),
            period = (doc.get("period") as? Number)?.toInt() ?: 1,
            subjectId = doc.getString("subjectId").orEmpty(),
            teacherId = doc.getString("teacherId").orEmpty(),
            room = doc.getString("room")?.takeIf { it.isNotBlank() },
            note = doc.getString("note")?.takeIf { it.isNotBlank() },
            customLabel = doc.getString("customLabel")?.takeIf { it.isNotBlank() },
            session = normalizedSession,
            actualPeriod = rawActual?.takeIf { it in 1..8 },
            campusId = doc.getString("campusId")?.takeIf { it.isNotBlank() } ?: defaultCampusId
        )
    }

    /** Read-only fetch of `cai_dat_he_thong/weeks_config` including locked week snapshots */
    suspend fun fetchWeeksConfig(campusId: String = activeCampusId): List<WeekInfo> {
        val doc = requireFirestore(campusId)
            .collection("cai_dat_he_thong")
            .document("weeks_config")
            .get()
            .await()

        if (!doc.exists()) return emptyList()
        val rawWeeks = doc.get("weeks") as? List<*> ?: return emptyList()

        return rawWeeks.mapNotNull { item ->
            val map = item as? Map<*, *> ?: return@mapNotNull null
            val weekNumber = (map["weekNumber"] as? Number)?.toInt() ?: return@mapNotNull null
            val startDate = map["startDate"] as? String ?: ""
            val endDate = map["endDate"] as? String ?: ""
            val name = map["name"] as? String ?: "Tuần $weekNumber"
            val isLocked = map["isLocked"] as? Boolean ?: false

            val lockedSubjects = (map["lockedSubjects"] as? List<*>)?.mapNotNull { subItem ->
                val sMap = subItem as? Map<*, *> ?: return@mapNotNull null
                val sId = sMap["id"] as? String ?: return@mapNotNull null
                val rawOverride = sMap["afternoonTeacherOverride"] as? Map<*, *>
                val overrideMap = rawOverride?.entries
                    ?.mapNotNull { (k, v) ->
                        val key = k as? String
                        val value = v as? String
                        if (!key.isNullOrBlank() && !value.isNullOrBlank()) key to value else null
                    }
                    ?.toMap()
                    .orEmpty()
                Subject(
                    id = sId,
                    name = sMap["name"] as? String ?: sId,
                    code = sMap["code"] as? String ?: "",
                    afternoonTeacherOverride = overrideMap
                )
            }

            val lockedAssignments = (map["lockedAssignments"] as? List<*>)?.mapNotNull { assItem ->
                val aMap = assItem as? Map<*, *> ?: return@mapNotNull null
                Assignment(
                    id = aMap["id"] as? String ?: "",
                    teacherId = aMap["teacherId"] as? String ?: "",
                    subjectId = aMap["subjectId"] as? String ?: "",
                    classId = aMap["classId"] as? String ?: "",
                    periodsPerWeek = (aMap["periodsPerWeek"] as? Number)?.toInt() ?: 0,
                    session = aMap["session"] as? String
                )
            }

            WeekInfo(
                weekNumber = weekNumber,
                startDate = startDate,
                endDate = endDate,
                name = name,
                isLocked = isLocked,
                lockedSubjects = lockedSubjects,
                lockedAssignments = lockedAssignments
            )
        }.sortedBy { it.weekNumber }
    }

    /** Read-only fetch of `cai_dat_he_thong/deleted_slots` */
    suspend fun fetchDeletedSlotKeys(campusId: String = activeCampusId): List<String> {
        val doc = requireFirestore(campusId)
            .collection("cai_dat_he_thong")
            .document("deleted_slots")
            .get()
            .await()

        if (!doc.exists()) return emptyList()
        val rawKeys = doc.get("keys") as? List<*> ?: return emptyList()
        return rawKeys.mapNotNull { it as? String }
    }
}
