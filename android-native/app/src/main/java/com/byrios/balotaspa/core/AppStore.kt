package com.byrios.balotaspa.core

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.byrios.balotaspa.BuildConfig
import com.byrios.balotaspa.loginEmailForUsername
import com.google.android.gms.tasks.Task
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import java.math.BigInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import org.json.JSONObject

/** Totals of the tickets loaded in the store (port of useStore.getGlobalStats). */
data class GlobalStats(
    val totalSales: Double,
    val totalCommission: Double,
    val totalPrizes: Double,
    val utility: Double,
)

/**
 * Whole app state (port of useStore.ts + AuthProvider.tsx + App.tsx connectivity logic).
 * State is exposed as Compose snapshot state; every mutation happens on the main thread.
 * Suspend actions throw [StoreException] with a user-facing Spanish message.
 */
class AppStore(context: Context) {
    private val appContext: Context = context.applicationContext
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
    private val passwordRecovery = PasswordRecovery()
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance()
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val adminEmail: String = BuildConfig.ADMIN_LOGIN_EMAIL
    private val connectivityManager: ConnectivityManager? = appContext.getSystemService(ConnectivityManager::class.java)

    // ---------------------------------------------------------------------
    // Auth / session state
    // ---------------------------------------------------------------------

    /** True while Firebase restores the session or the profile is validated. */
    var authLoading by mutableStateOf(true)
        private set
    var authError by mutableStateOf<String?>(null)
        private set
    /** Null means "show the login screen". */
    var currentUser by mutableStateOf<AppUser?>(null)
        private set
    var pendingPasswordEmail by mutableStateOf<String?>(null)
        private set
    /** Name shown in the daily welcome overlay (null when hidden). */
    var welcomeName by mutableStateOf<String?>(null)
        private set
    val showWelcome: Boolean get() = welcomeName != null
    /** Username to prefill in the login form (web localStorage 'lottopro_remembered_email'). */
    var rememberedUsername by mutableStateOf("")
        private set
    /** Initial state of the "Recordar usuario" checkbox. */
    var isUserRemembered by mutableStateOf(false)
        private set

    /** False shows the blocking "Sin conexión" screen (web App.tsx). */
    var isOnline by mutableStateOf(true)
        private set
    var isCheckingConnection by mutableStateOf(false)
        private set

    // ---------------------------------------------------------------------
    // Data state
    // ---------------------------------------------------------------------

    var draws by mutableStateOf<List<Draw>>(emptyList())
        private set
    /** Tickets of the current business day (all users for CEO, own otherwise), newest first, prizes recalculated. */
    var tickets by mutableStateOf<List<Ticket>>(emptyList())
        private set
    /** All profiles (CEO only; empty for other roles). */
    var users by mutableStateOf<List<AppUser>>(emptyList())
        private set
    var settings by mutableStateOf(AppSettings())
        private set
    var isTicketsRefreshing by mutableStateOf(false)
        private set
    var lastTicketsSyncAt by mutableStateOf<Long?>(null)
        private set
    var nextTicketSequence by mutableIntStateOf(prefs.getInt(KEY_NEXT_SEQUENCE, 1))
        private set
    /** Increments every time the app returns to the foreground (use as `rememberMinuteTick(store.resumeTick)`). */
    var resumeTick by mutableIntStateOf(0)
        private set

    private val lastSelectedDrawIdState = mutableStateOf(prefs.getString(KEY_LAST_DRAW, null))
    /** Persisted in SharedPreferences (the web keeps it only in memory). */
    var lastSelectedDrawId: String?
        get() = lastSelectedDrawIdState.value
        set(value) {
            lastSelectedDrawIdState.value = value
            prefs.edit().apply { if (value == null) remove(KEY_LAST_DRAW) else putString(KEY_LAST_DRAW, value) }.apply()
        }

    private val currentPageState = mutableStateOf(
        prefs.getString(KEY_CURRENT_PAGE, null)?.let { name -> Page.entries.firstOrNull { it.name == name } } ?: Page.SALES,
    )
    var currentPage: Page
        get() = currentPageState.value
        set(value) {
            currentPageState.value = value
            prefs.edit().putString(KEY_CURRENT_PAGE, value.name).apply()
        }

    /** Ticket to copy into the sales form (web `reusedTicket`). */
    var reusedTicket by mutableStateOf<Ticket?>(null)
    /** Draws being edited; [updateTicket] uses it by default and clears it after saving. */
    var editingDrawIds by mutableStateOf<List<String>?>(null)
    private val editingTicketState = mutableStateOf<Ticket?>(null)
    /** Ticket being edited; setting null also clears [editingDrawIds] (web setEditingTicket). */
    var editingTicket: Ticket?
        get() = editingTicketState.value
        set(value) {
            editingTicketState.value = value
            if (value == null) editingDrawIds = null
        }

    // ---------------------------------------------------------------------
    // Internal state
    // ---------------------------------------------------------------------

    private var manualLogin = false
    private var forcedLogoutMessage: String? = null
    private var authJob: Job? = null
    private var welcomeJob: Job? = null
    private var ticketsOwnerId: String? = null
    /** Usuario cuyo listener de tickets del día ya respondió (requisito para validar límites por vendedor). */
    private var ticketsLoadedFor by mutableStateOf<String?>(null)
    /** Caché de `saleCounters` por id; solo la usan los vendedores (el Admin suma sus tickets en vivo). */
    private var sharedSaleCounters by mutableStateOf<Map<String, SaleUsage>>(emptyMap())
    private var adminDrawSettings: Map<String, Map<String, Any?>> = emptyMap()
    private var refreshTick = 0
    private var subscriptionKey: String? = null
    private val dataListeners = mutableListOf<ListenerRegistration>()
    private var ticketListener: ListenerRegistration? = null
    private var ticketWindow by mutableStateOf<SalesWindow?>(null)
    val activeDrawDay: Long? get() = ticketWindow?.day
    private var ticketGeneration = 0L
    private var connectionCheck: Deferred<Boolean>? = null
    private var lastConnectionCheckAt = 0L
    private var offlineRetryJob: Job? = null
    private var closed = false
    /** Fallback for legacy draws whose day still starts at 02:00 in Panama. */
    private var lastBusinessDate = getBusinessDate()
    private var dayWatchJob: Job? = null
    /** Sorteos cuyos resultados son de un día anterior: ya no se muestran y el Admin los archiva. */
    private var staleResultDrawIds: Set<String> = emptySet()
    private val archivingResultDrawIds = mutableSetOf<String>()

    private val authStateListener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        handleAuthState(firebaseAuth.currentUser)
    }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            scope.launch { refreshConnectionState(force = true) }
        }

        override fun onLost(network: Network) {
            scope.launch { refreshConnectionState(force = true) }
        }
    }

    init {
        prefs.getString(KEY_REMEMBERED_USERNAME, null)?.takeIf { it.isNotEmpty() }?.let { saved ->
            rememberedUsername = com.byrios.balotaspa.core.rememberedUsername(saved, adminEmail)
            isUserRemembered = true
        }
        ServerTime.startPeriodicSync()
        runCatching { connectivityManager?.registerDefaultNetworkCallback(networkCallback) }
            .onFailure { Log.w(TAG, "No se pudo registrar el monitor de red", it) }
        scope.launch { refreshConnectionState(force = true) }
        auth.addAuthStateListener(authStateListener)
    }

    // ---------------------------------------------------------------------
    // Auth
    // ---------------------------------------------------------------------

    fun dismissWelcome() {
        welcomeJob?.cancel()
        welcomeJob = null
        welcomeName = null
    }

    fun clearAuthError() {
        authError = null
    }

    /** Port of AuthProvider.handleLogin (same validation and messages). */
    fun signIn(username: String, password: String, rememberUser: Boolean) {
        authError = null
        if (username.isBlank() || password.isBlank()) {
            authError = "Usuario y contraseña son requeridos."
            return
        }
        val loginEmail = try {
            loginEmailForUsername(username, adminEmail)
        } catch (error: IllegalArgumentException) {
            authError = error.message ?: "No se pudo validar el usuario."
            return
        }
        authLoading = true
        manualLogin = true
        if (rememberUser) {
            val normalized = normalizeUsername(username)
            prefs.edit().putString(KEY_REMEMBERED_USERNAME, normalized).apply()
            rememberedUsername = com.byrios.balotaspa.core.rememberedUsername(normalized, adminEmail)
            isUserRemembered = true
        } else {
            prefs.edit().remove(KEY_REMEMBERED_USERNAME).apply()
            rememberedUsername = ""
            isUserRemembered = false
        }
        scope.launch {
            try {
                auth.signInWithEmailAndPassword(loginEmail, password).await()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.w(TAG, "Login failed", error)
                manualLogin = false
                if (password == TEMPORARY_PASSWORD && (error is FirebaseAuthInvalidCredentialsException ||
                        (error is FirebaseAuthInvalidUserException && error.errorCode != "ERROR_USER_DISABLED"))) {
                    pendingPasswordEmail = loginEmail
                    authError = null
                } else {
                    authError = signInErrorMessage(error)
                }
                authLoading = false
            }
        }
    }

    /** Port of Sidebar.handleLogout. */
    fun signOut() {
        manualLogin = false
        dismissWelcome()
        auth.signOut()
        applyCurrentUser(null)
    }

    private fun signInErrorMessage(error: Exception): String = when {
        error is FirebaseAuthInvalidCredentialsException -> "Usuario o contraseña incorrecta"
        error is FirebaseAuthInvalidUserException && error.errorCode != "ERROR_USER_DISABLED" -> "Usuario o contraseña incorrecta"
        error is FirebaseNetworkException -> "No se pudo conectar con el servicio de acceso. Comprueba internet e intenta de nuevo."
        else -> "No se pudo conectar con el servicio de acceso. Intenta de nuevo."
    }

    private fun handleAuthState(firebaseUser: FirebaseUser?) {
        if (closed) return
        if (firebaseUser != null && currentUser?.id == firebaseUser.uid && authJob?.isActive != true && !manualLogin) return
        authJob?.cancel()
        authError = null

        if (firebaseUser == null) {
            applyCurrentUser(null)
            authError = forcedLogoutMessage
            forcedLogoutMessage = null
            manualLogin = false
            authLoading = false
            return
        }

        authLoading = true

        authJob = scope.launch {
            try {
                val userData = fetchProfile(firebaseUser.uid)
                if (userData.status != "active") {
                    manualLogin = false
                    forcedLogoutMessage = "Tu cuenta fue desactivada. Contacta al administrador."
                    auth.signOut()
                    applyCurrentUser(null)
                } else {
                    applyCurrentUser(userData)
                    if (manualLogin && currentUser != null) {
                        showDailyWelcome(firebaseUser.uid, userData.name)
                    }
                    manualLogin = false
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                manualLogin = false
                Log.e(TAG, "Auth state change error", error)
                val message = if (error is FirebaseFirestoreException && error.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                    "Firebase no permite validar tu perfil. Contacta al administrador."
                } else {
                    "No se pudo validar tu cuenta. Comprueba tu conexión o contacta al administrador."
                }
                authError = message
                if (auth.currentUser != null) {
                    // Keep a message after the sign-out callback (the web loses the generic one).
                    if (forcedLogoutMessage == null) forcedLogoutMessage = message
                    auth.signOut()
                } else {
                    forcedLogoutMessage = null
                }
                applyCurrentUser(null)
            }
            authLoading = false
        }
    }

    private suspend fun fetchProfile(uid: String): AppUser {
        val snapshot = db.collection("users").document(uid).get(Source.SERVER).await()
        if (!snapshot.exists()) {
            forcedLogoutMessage = "La cuenta no tiene un perfil configurado. Contacta al administrador."
            throw IllegalStateException("User profile not found in database.")
        }
        val data: Map<String, Any?> = snapshot.data ?: emptyMap()
        if (normalizeUserRole(data["role"]) == null) {
            forcedLogoutMessage = "El rol de esta cuenta ya no está disponible. Contacta al administrador."
            throw IllegalStateException("Unsupported user role.")
        }
        val profile = appUserFromMap(snapshot.id, data) ?: throw IllegalStateException("Invalid user profile.")
        if (!profile.passwordChangeRequired && profile.passwordValidAfter > 0) {
            val claims = auth.currentUser?.takeIf { it.uid == uid }?.getIdToken(false)?.await()?.claims
            val signedInAt = (claims?.get("auth_time") as? Number)?.toLong() ?: 0L
            if (signedInAt < profile.passwordValidAfter) {
                forcedLogoutMessage = "Tu contraseña cambió. Vuelve a iniciar sesión con la contraseña vigente."
                throw IllegalStateException("Session predates password rotation.")
            }
        }
        return profile
    }

    private fun showDailyWelcome(uid: String, name: String) {
        val key = "$KEY_WELCOME_PREFIX$uid"
        val businessDate = getBusinessDate()
        if (prefs.getString(key, null) == businessDate) return
        prefs.edit().putString(key, businessDate).apply()
        welcomeJob?.cancel()
        welcomeName = name
        welcomeJob = scope.launch {
            delay(WELCOME_DURATION_MS)
            welcomeName = null
        }
    }

    private fun applyCurrentUser(user: AppUser?) {
        val active = user?.takeIf { it.status == "active" }
        if (active?.passwordChangeRequired == true) {
            forceLogout("El administrador restableció tu acceso. Usa la contraseña temporal y el código privado que te entregó.")
            return
        }
        pendingPasswordEmail = null
        val accepted = active
        if (currentUser?.id != accepted?.id || currentUser?.role != accepted?.role) {
            tickets = emptyList()
            ticketsLoadedFor = null
            sharedSaleCounters = emptyMap()
            users = emptyList()
            adminDrawSettings = emptyMap()
            draws = emptyList()
            settings = AppSettings()
            reusedTicket = null
            editingTicket = null
            currentPage = Page.SALES
        }
        currentUser = accepted
        saveCachedUser(accepted)
        ensureSubscriptions()
    }

    private fun forceLogout(message: String) {
        manualLogin = false
        forcedLogoutMessage = message
        applyCurrentUser(null)
        auth.signOut()
    }

    private fun requireActiveUser(): AppUser {
        val user = currentUser
        if (user == null || user.status != "active" || auth.currentUser?.uid != user.id) {
            throw StoreException("Inicia sesión con una cuenta activa.")
        }
        return user
    }

    private fun requireAdmin() {
        if (requireActiveUser().role != UserRole.CEO) throw StoreException("Solo el administrador puede realizar esta acción.")
    }

    internal suspend fun resetUserPassword(userId: String): RecoveryReceipt {
        requireAdmin()
        val actor = auth.currentUser ?: throw StoreException("Vuelve a iniciar sesión.")
        if (userId == actor.uid || users.none { it.id == userId && it.role == UserRole.VENDEDOR && it.status == "active" }) {
            throw StoreException("Selecciona la cuenta de otro vendedor activo.")
        }
        return passwordRecovery.reset(userId)
    }

    fun beginTemporaryPasswordChange(username: String, temporary: String) {
        if (auth.currentUser != null) return
        authError = null
        if (username.isBlank() || temporary != TEMPORARY_PASSWORD) {
            authError = "Escribe tu usuario y la contraseña temporal que te entregó el administrador."
            return
        }
        pendingPasswordEmail = try {
            loginEmailForUsername(username, adminEmail)
        } catch (_: IllegalArgumentException) {
            authError = "Comprueba el nombre de usuario."
            null
        }
    }

    suspend fun completeTemporaryPasswordChange(code: String, password: String, confirmation: String) {
        val email = pendingPasswordEmail ?: throw StoreException("Escribe tu usuario y la contraseña temporal.")
        if (!recoveryCodePattern.matches(code.trim())) {
            throw StoreException("Escribe el código privado completo que te dio el administrador.")
        }
        replacementPasswordError(password, confirmation)?.let { throw StoreException(it) }
        passwordRecovery.complete(email, code.trim(), password)
        pendingPasswordEmail = null
        authError = "Contraseña actualizada. Inicia sesión con tu nueva contraseña."
    }

    private fun withAdminDrawSettings(draw: Draw): Draw {
        val privateData = adminDrawSettings[draw.id]
        val currentCut = privateData?.takeIf {
            draw.scheduleDays == null || (it["baselineDay"] as? Number)?.toLong() == draw.currentDrawDay()
        }
        return draw.copy(excessBaseline = currentCut?.let { drawFromMap(draw.id, it)?.excessBaseline })
    }

    // ---------------------------------------------------------------------
    // Connectivity (App.tsx refreshConnectionState / checkConnectivity)
    // ---------------------------------------------------------------------

    /** Forces a connectivity check (button "Reintentar" of the offline screen). */
    fun retryConnection() {
        scope.launch { refreshConnectionState(force = true) }
    }

    /** Same as [retryConnection] but suspends until the check finishes; returns true when online. */
    suspend fun checkConnection(): Boolean = refreshConnectionState(force = true)

    /** Call from Activity.onResume (web `visibilitychange` -> visible). */
    fun onAppResumed() {
        resumeTick++
        checkBusinessDayChange()
        scope.launch { refreshConnectionState(force = false) }
        scope.launch { ServerTime.sync() }
    }

    private suspend fun refreshConnectionState(force: Boolean): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (!force && lastConnectionCheckAt != 0L && now - lastConnectionCheckAt < CONNECTION_CHECK_THROTTLE_MS) return isOnline
        connectionCheck?.takeIf { it.isActive }?.let { return it.await() }

        lastConnectionCheckAt = now
        isCheckingConnection = true
        val check = scope.async {
            val reachable = checkConnectivity()
            applyOnline(reachable)
            reachable
        }
        connectionCheck = check
        return try {
            check.await()
        } finally {
            if (connectionCheck === check) {
                connectionCheck = null
                isCheckingConnection = false
            }
        }
    }

    private suspend fun checkConnectivity(): Boolean {
        if (!hasNetwork()) return false
        repeat(CONNECTION_ATTEMPTS) {
            if (ServerTime.sync()) return true
            if (!hasNetwork()) return false
            delay(CONNECTION_RETRY_DELAY_MS)
        }
        return false
    }

    private fun hasNetwork(): Boolean {
        val manager = connectivityManager ?: return true
        return runCatching {
            val network = manager.activeNetwork ?: return false
            manager.getNetworkCapabilities(network)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        }.getOrDefault(true)
    }

    private fun applyOnline(reachable: Boolean) {
        isOnline = reachable
        if (reachable) {
            offlineRetryJob?.cancel()
            offlineRetryJob = null
        } else if (offlineRetryJob?.isActive != true) {
            offlineRetryJob = scope.launch {
                while (isActive) {
                    delay(OFFLINE_RETRY_MS)
                    refreshConnectionState(force = true)
                }
            }
        }
    }

    // ---------------------------------------------------------------------
    // Live data subscriptions (AuthProvider effect keyed by id | role | refreshTick)
    // ---------------------------------------------------------------------

    /** Port of utils/softRefresh: re-enables the network and re-subscribes every listener. */
    fun softRefresh() {
        db.enableNetwork().addOnFailureListener { Log.w(TAG, "enableNetwork failed", it) }
        refreshTick++
        ensureSubscriptions()
    }

    /** [softRefresh] plus the 600 ms wait of the web (for pull-to-refresh indicators). */
    suspend fun refresh() {
        softRefresh()
        delay(SOFT_REFRESH_WAIT_MS)
    }

    private fun ensureSubscriptions() {
        if (closed) return
        val user = currentUser
        val key = user?.let { "${it.id}|${it.role.wire}|$refreshTick" }
        if (key == subscriptionKey) return
        stopDataSubscriptions()
        subscriptionKey = key
        if (user == null) {
            dayWatchJob?.cancel()
            dayWatchJob = null
            tickets = emptyList()
            users = emptyList()
            ticketsOwnerId = null
            ticketsLoadedFor = null
            isTicketsRefreshing = false
            return
        }
        startDataSubscriptions(user)
    }

    private fun stopDataSubscriptions() {
        ticketGeneration++
        ticketListener?.remove()
        ticketListener = null
        dataListeners.forEach { it.remove() }
        dataListeners.clear()
    }

    /** Scheduled periods end at midnight in Panama; legacy draws still roll over at 02:00. */
    private fun startDayWatch() {
        if (dayWatchJob?.isActive == true) return
        dayWatchJob = scope.launch {
            while (isActive) {
                val now = ServerTime.now()
                val untilNextDay = minOf(panamaMidnight(panamaDay(now) + 1), getBusinessDayStart(now) + DAY_MS) - now
                delay(untilNextDay.coerceAtLeast(0L) + DAY_CHANGE_MARGIN_MS)
                checkBusinessDayChange()
            }
        }
    }

    /** `delay` no avanza con el teléfono dormido: también se comprueba al volver a la app. */
    private fun checkBusinessDayChange() {
        val today = getBusinessDate()
        val next = salesWindow(draws)
        if (ticketWindow == next && (draws.any { it.scheduleDays != null } || today == lastBusinessDate)) return
        lastBusinessDate = today
        draws = draws.map { withAdminDrawSettings(it.withoutStaleResults(today)) }
        tickets = tickets.mapNotNull { next?.include(it) }
        editingTicket = null
        reusedTicket = null
        sharedSaleCounters = emptyMap()
        ticketWindow = next
        if (currentUser != null) softRefresh()
    }

    /**
     * Guarda en `archives` los resultados de días anteriores y los quita del sorteo, como hacía a las 02:00 la función
     * programada de la web. Solo escribe el Admin; los demás usuarios ya no los ven aunque sigan en el documento.
     */
    private fun archiveStaleResults(drawIds: Collection<String>) {
        drawIds.filter { archivingResultDrawIds.add(it) }.forEach { drawId ->
            scope.launch {
                try {
                    tryArchiveResultsOf(drawId)
                } finally {
                    archivingResultDrawIds.remove(drawId)
                }
            }
        }
    }

    private suspend fun tryArchiveResultsOf(drawId: String) {
        try {
            archiveResultsOf(drawId)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.w(TAG, "No se pudieron archivar los resultados de $drawId", error)
        }
    }

    /** Transacción: relee el sorteo, comprueba que sus resultados siguen siendo de un día anterior, los archiva y los borra. */
    private suspend fun archiveResultsOf(drawId: String): Boolean {
        val drawRef = db.collection("draws").document(drawId)
        return db.runTransaction { transaction ->
            val stale = transaction.get(drawRef).data?.let { drawFromMap(drawId, it) }?.takeIf { it.hasStaleResults() }
            val businessDate = stale?.let(::archivedResultsDate)
            val archive = stale?.let(::archivedResultsData)
            if (stale?.scheduleDays != null) {
                // Scheduled results were saved to the period atomically when they were entered.
                transaction.update(drawRef, mapOf("results" to FieldValue.delete(), "resultsEnteredAt" to FieldValue.delete(), "resultDay" to FieldValue.delete()))
                true
            } else if (businessDate == null || archive == null) {
                false
            } else {
                val archiveRef = db.collection(RESULTS_ARCHIVE_COLLECTION).document(resultsArchiveId(businessDate, drawId))
                transaction.set(archiveRef, archive + ("archivedAt" to FieldValue.serverTimestamp()))
                transaction.update(drawRef, mapOf("results" to FieldValue.delete(), "resultsEnteredAt" to FieldValue.delete()))
                true
            }
        }.await()
    }

    private fun startDataSubscriptions(user: AppUser) {
        startDayWatch()
        val today = getBusinessDate()
        lastBusinessDate = today
        if (ticketsOwnerId != user.id) tickets = emptyList()
        ticketsLoadedFor = null
        ticketsOwnerId = user.id
        isTicketsRefreshing = true
        if (user.role != UserRole.CEO) users = emptyList()

        var receivedDrawsSnapshot = false
        dataListeners += db.collection("draws").addSnapshotListener { snapshot, error ->
            if (currentUser?.id != user.id || currentUser?.role != user.role) return@addSnapshotListener
            if (error != null || snapshot == null) {
                Log.e(TAG, "Draws subscription error", error)
                return@addSnapshotListener
            }
            val businessDate = getBusinessDate()
            val storedDraws = snapshot.documents.mapNotNull { drawFromMap(it.id, it.data ?: emptyMap()) }
            val staleDrawIds = storedDraws.filter { it.hasStaleResults(businessDate) }.map { it.id }.toSet()
            staleResultDrawIds = staleDrawIds
            val remoteDraws = storedDraws.map { it.withoutStaleResults(businessDate) }.map(::withAdminDrawSettings)
            val previousDraws = draws
            val shouldRecalculate = !receivedDrawsSnapshot || snapshot.documentChanges.any { change ->
                if (change.type != DocumentChange.Type.MODIFIED) return@any true
                val next = drawFromMap(change.document.id, change.document.data)?.withoutStaleResults(businessDate)
                    ?: return@any true
                !isExcessOnlyDrawChange(previousDraws.firstOrNull { it.id == change.document.id }, next)
            }
            receivedDrawsSnapshot = true
            val remoteIds = remoteDraws.map { it.id }.toSet()
            draws = remoteDraws + previousDraws.map { it.withoutStaleResults(businessDate) }
                .filter { it.id !in remoteIds && it.results != null }
            subscribeTickets(user, salesWindow(draws))
            if (shouldRecalculate) recalculatePrizes()
            if (user.role == UserRole.CEO && staleDrawIds.isNotEmpty()) archiveStaleResults(staleDrawIds)
        }

        val settingsRef = db.collection("gameSettings")
        dataListeners += settingsRef.document("general").addSnapshotListener { snapshot, error ->
            if (currentUser?.id != user.id || currentUser?.role != user.role) return@addSnapshotListener
            if (error != null || snapshot == null) {
                Log.e(TAG, "General settings subscription error", error)
                return@addSnapshotListener
            }
            if (!snapshot.exists()) return@addSnapshotListener
            val data: Map<String, Any?> = snapshot.data ?: emptyMap()
            val resetAt = millisOf(data["sessionResetAt"]) ?: 0L
            val lastSignInAt = auth.currentUser?.metadata?.lastSignInTimestamp
            if (resetAt > 0 && lastSignInAt != null && lastSignInAt > 0 && resetAt > lastSignInAt) {
                forcedLogoutMessage = "Tu sesión se cerró al iniciar el nuevo día. Inicia sesión nuevamente."
                manualLogin = false
                lastSelectedDrawId = null
                applyCurrentUser(null)
                auth.signOut()
                return@addSnapshotListener
            }
            settings = settings.mergeGeneral(data)
        }
        dataListeners += settingsRef.document("pale").addSnapshotListener { snapshot, error ->
            if (currentUser?.id != user.id || currentUser?.role != user.role) return@addSnapshotListener
            if (error != null || snapshot == null) {
                Log.e(TAG, "Pale settings subscription error", error)
                return@addSnapshotListener
            }
            val data = snapshot.data ?: return@addSnapshotListener
            settings = settings.copy(pale = settings.pale.merge(data))
        }
        dataListeners += settingsRef.document("billete").addSnapshotListener { snapshot, error ->
            if (currentUser?.id != user.id || currentUser?.role != user.role) return@addSnapshotListener
            if (error != null || snapshot == null) {
                Log.e(TAG, "Billete settings subscription error", error)
                return@addSnapshotListener
            }
            val data = snapshot.data ?: return@addSnapshotListener
            settings = settings.copy(billete = settings.billete.merge(data))
        }

        dataListeners += db.collection("users").document(user.id).addSnapshotListener { snapshot, error ->
            if (currentUser?.id != user.id) return@addSnapshotListener
            if (error != null || snapshot == null) {
                Log.e(TAG, "Profile subscription error", error)
                if (error?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                    forceLogout("No se pudo verificar el acceso de tu cuenta. Inicia sesión nuevamente.")
                }
                return@addSnapshotListener
            }
            if (snapshot.metadata.isFromCache && !snapshot.exists()) return@addSnapshotListener
            val profileData: Map<String, Any?>? = if (snapshot.exists()) snapshot.data else null
            val role = profileData?.let { normalizeUserRole(it["role"]) }
            val profile = if (profileData != null && role != null) appUserFromMap(snapshot.id, profileData) else null
            if (profile == null || profile.status != "active") {
                forceLogout(
                    if (profileData != null && role == null) {
                        "El rol de esta cuenta ya no está disponible. Contacta al administrador."
                    } else {
                        "Tu cuenta fue desactivada. Contacta al administrador."
                    },
                )
                return@addSnapshotListener
            }
            applyCurrentUser(profile)
        }

        if (user.role == UserRole.CEO) {
            dataListeners += db.collection("drawAdminSettings").addSnapshotListener { snapshot, error ->
                if (currentUser?.id != user.id || currentUser?.role != UserRole.CEO) return@addSnapshotListener
                if (error != null || snapshot == null) {
                    Log.e(TAG, "Private draw settings subscription error", error)
                    return@addSnapshotListener
                }
                adminDrawSettings = snapshot.documents.associate { it.id to (it.data ?: emptyMap()) }
                draws = draws.map(::withAdminDrawSettings)
                snapshot.documentChanges.forEach { change ->
                    if (change.type != DocumentChange.Type.REMOVED && change.document.get("excessThreshold") is Number) {
                        migrateLegacyThreshold(change.document.reference)
                    }
                }
            }
            dataListeners += db.collection("users").addSnapshotListener { snapshot, error ->
                if (currentUser?.id != user.id || currentUser?.role != UserRole.CEO) return@addSnapshotListener
                if (error != null || snapshot == null) {
                    Log.e(TAG, "Users subscription error", error)
                    return@addSnapshotListener
                }
                users = snapshot.documents.mapNotNull { userDoc ->
                    appUserFromMap(userDoc.id, userDoc.data ?: emptyMap()).also {
                        if (it == null) Log.w(TAG, "Usuario omitido por rol no compatible: ${userDoc.id}")
                    }
                }
            }
        }
    }

    private fun subscribeTickets(user: AppUser, window: SalesWindow?) {
        if (window == ticketWindow && ticketListener != null) return
        val generation = ++ticketGeneration
        ticketListener?.remove()
        ticketListener = null
        if (ticketWindow != window) {
            editingTicket = null
            reusedTicket = null
            sharedSaleCounters = emptyMap()
        }
        ticketWindow = window
        ticketsLoadedFor = null
        tickets = tickets.mapNotNull { window?.include(it) }
        isTicketsRefreshing = window != null
        if (window == null) {
            ticketsLoadedFor = user.id
            return
        }
        val base = db.collection("tickets")
        val query = if (user.role == UserRole.CEO) base else base.whereEqualTo("userId", user.id)
        ticketListener = query.whereGreaterThanOrEqualTo("timestamp", window.start)
            .whereLessThan("timestamp", window.end).orderBy("timestamp", Query.Direction.DESCENDING)
            .addSnapshotListener { snapshot, error ->
                if (ticketGeneration != generation || currentUser?.id != user.id || currentUser?.role != user.role) return@addSnapshotListener
                isTicketsRefreshing = false
                if (error != null || snapshot == null) {
                    Log.e(TAG, "Tickets subscription error", error)
                    ticketsLoadedFor = null
                    return@addSnapshotListener
                }
                tickets = snapshot.documents.mapNotNull { doc -> doc.data?.let { ticketFromMap(doc.id, it) }?.let(window::include) }
                ticketsLoadedFor = user.id
                lastTicketsSyncAt = System.currentTimeMillis()
                recalculatePrizes()
            }
    }

    /** Removes every listener and cancels pending work. The store cannot be used afterwards. */
    fun close() {
        closed = true
        auth.removeAuthStateListener(authStateListener)
        stopDataSubscriptions()
        subscriptionKey = null
        runCatching { connectivityManager?.unregisterNetworkCallback(networkCallback) }
        ServerTime.stopPeriodicSync()
        scope.cancel()
    }

    // ---------------------------------------------------------------------
    // Derived data
    // ---------------------------------------------------------------------

    /** Port of useStore.recalculatePrizes: recomputes prizes of [ticketIds] (all when null/empty). */
    fun recalculatePrizes(ticketIds: Collection<String>? = null) {
        val targets = ticketIds?.takeIf { it.isNotEmpty() }?.toSet()
        val drawMap = draws.associateBy { it.id }
        val currentSettings = settings
        tickets = tickets.map { ticket ->
            if (targets == null || ticket.id in targets) recalculateTicketPrizes(ticket, drawMap, currentSettings) else ticket
        }
    }

    /** Tickets with prizes computed from the current draws/results and settings (does not modify state). */
    fun recalculatedTickets(): List<Ticket> = recalculateTicketPrizes(tickets, draws, settings)

    fun getGlobalStats(): GlobalStats {
        val totalSales = tickets.sumOf { it.total }
        val totalCommission = toFixed2(tickets.sumOf { it.commission })
        val totalPrizes = tickets.sumOf { it.totalPrize ?: 0.0 }
        return GlobalStats(totalSales, totalCommission, totalPrizes, toFixed2(totalSales - totalCommission - totalPrizes))
    }

    fun incrementSequence() {
        nextTicketSequence += 1
        prefs.edit().putInt(KEY_NEXT_SEQUENCE, nextTicketSequence).apply()
    }

    // ---------------------------------------------------------------------
    // Draw actions
    // ---------------------------------------------------------------------

    /** setDoc draws/{id} (local state is updated first, like the web). */
    suspend fun addDraw(draw: Draw) {
        requireAdmin()
        draw.scheduleDays?.let {
            saveSchedule(draw.id, it, draw.toPublicFirestore(), creating = true)
            return
        }
        guarded("No se pudo guardar el sorteo.") {
            db.collection("draws").document(draw.id).set(nonNullValues(draw.toPublicFirestore())).await()
        }
        draws = draws.filterNot { it.id == draw.id } + draw
    }

    /**
     * setDoc merge of [changes] (Draw field names; model values are converted with [firestoreValue]).
     * Null values are omitted like `undefined` in the web; use FieldValue.delete() to remove a field.
     */
    suspend fun updateDraw(id: String, changes: Map<String, Any?>) {
        requireAdmin()
        if (changes.keys.any { it.startsWith("saleTransfer") }) {
            throw StoreException("El traslado de fecha solo se puede ejecutar desde la opción del sorteo.")
        }
        if ("scheduleDays" in changes) {
            val days = (changes["scheduleDays"] as? List<*>)?.map { (it as Number).toLong() }
                ?: throw StoreException("Selecciona las fechas del sorteo.")
            saveSchedule(id, days, changes)
            return
        }
        if (changes.keys.any { it == "excessBaseline" || it == "excessThreshold" }) {
            throw StoreException("Los excedentes se guardan en la configuración privada del administrador.")
        }
        if (draws.firstOrNull { it.id == id }?.saleTransferFromDay != null) {
            throw StoreException("Completa el traslado pendiente antes de editar el sorteo.")
        }
        guarded("No se pudo actualizar el sorteo.") {
            db.collection("draws").document(id).set(firestoreChanges(changes), SetOptions.merge()).await()
        }
        draws = draws.map { draw ->
            if (draw.id == id) drawFromMap(id, mergeChanges(draw.toFirestore(), changes)) ?: draw else draw
        }
    }

    /** Convenience: merges every non-null field of [draw]. */
    suspend fun updateDraw(draw: Draw) {
        updateDraw(draw.id, draw.toPublicFirestore())
    }

    suspend fun deleteDraw(id: String) {
        requireAdmin()
        if (draws.firstOrNull { it.id == id }?.saleTransferFromDay != null) {
            throw StoreException("Completa el traslado pendiente antes de eliminar el sorteo.")
        }
        if (draws.firstOrNull { it.id == id }?.currentDrawDay() != null) {
            throw StoreException("No se puede eliminar un sorteo con fechas pendientes.")
        }
        guarded("No se pudo eliminar el sorteo.") {
            db.runBatch { batch ->
                batch.delete(db.collection("draws").document(id))
                batch.delete(db.collection("drawAdminSettings").document(id))
            }.await()
        }
        draws = draws.filterNot { it.id == id }
    }

    private suspend fun saveSchedule(id: String, days: List<Long>, changes: Map<String, Any?>, creating: Boolean = false) {
        val drawRef = db.collection("draws").document(id)
        val periods = db.collection("drawPeriods")
        val observed = draws.firstOrNull { it.id == id }?.scheduleDays
        guarded("No se pudo guardar el calendario.") {
            db.runTransaction<Unit> { tx ->
                val snapshot = tx.get(drawRef)
                val previous = snapshot.data?.let { drawFromMap(id, it) }
                if (creating == snapshot.exists() || previous?.scheduleDays != observed) {
                    throw StoreException("El sorteo cambió. Vuelve a abrir sus ajustes.")
                }
                if (previous?.saleTransferFromDay != null) {
                    throw StoreException("Completa el traslado pendiente antes de editar el calendario.")
                }
                val now = ServerTime.now()
                val today = panamaDay(now)
                validateSchedule(days, previous, today)
                val active = previous?.currentDrawDay(today)
                if (active == today && previous != null && hasDrawClosedByTime(previous, getCurrentTimeMinutes(now), today)
                    && changes["closeTimeSort"] is Number && (changes["closeTimeSort"] as Number).toInt() != previous.closeTimeSort) {
                    throw StoreException("No se puede cambiar el cierre de un sorteo ya cerrado.")
                }
                val oldDays = previous?.scheduleDays.orEmpty()
                val start = when {
                    active != null -> previous.windowFor(active).start
                    previous?.scheduleDays != null -> panamaMidnight(today)
                    else -> getBusinessDayStart(now)
                }
                val legacyResults = previous?.takeIf { it.scheduleDays == null && !it.results.isNullOrEmpty() }
                if (legacyResults != null && (legacyResults.hasStaleResults() || days.first() != today)) {
                    throw StoreException("Archiva primero los resultados anteriores o conserva hoy como primera fecha.")
                }
                val businessDate = getBusinessDate(now)
                val firstDate = java.time.LocalDate.ofEpochDay(days.first()).toString()
                val counters = db.collection(SALE_COUNTERS_COLLECTION)
                val legacyCounter = if (previous != null && previous.scheduleDays == null && businessDate != firstDate) {
                    tx.get(counters.document(saleCounterId(id, businessDate))).data
                } else null
                val privateRef = db.collection("drawAdminSettings").document(id)
                val adoptBaseline = previous != null && previous.scheduleDays == null && tx.get(privateRef).contains("excessBaseline")
                val data = firestoreChanges(changes) + mapOf("scheduleDays" to days, "scheduleStart" to start) +
                    (if (legacyResults != null) mapOf("resultDay" to days.first()) else emptyMap())
                tx.set(drawRef, data, SetOptions.merge())
                if (adoptBaseline) tx.update(privateRef, "baselineDay", days.first())
                if (legacyCounter != null) tx.set(counters.document(saleCounterId(id, firstDate)), legacyCounter + ("businessDate" to firstDate))
                (oldDays - days.toSet()).filter { it >= today }.forEach { tx.delete(periods.document(it.toString())) }
                days.forEachIndexed { index, day ->
                    val periodData = mapOf(
                        "drawId" to id, "drawDay" to day, "drawName" to (data["name"] ?: previous?.name.orEmpty()),
                        "drawTime" to (data["drawTime"] ?: previous?.drawTime.orEmpty()),
                        "startAt" to if (index == 0) start else panamaMidnight(days[index - 1] + 1),
                        "endAt" to panamaMidnight(day + 1),
                    )
                    val savedResults = if (index == 0 && legacyResults != null) mapOf("results" to legacyResults.results) else emptyMap()
                    tx.set(periods.document(day.toString()), periodData + savedResults, SetOptions.merge())
                }
            }.await()
        }
    }

    /**
     * Reassigns every live ticket in the active draw period to a later date. A marker on the draw
     * freezes new sales and makes interrupted batches resumable without changing any other ticket field.
     */
    suspend fun transferSalesToDate(drawId: String, targetDay: Long): Int {
        requireAdmin()
        val drawRef = db.collection("draws").document(drawId)
        val prepared = guarded("No se pudo iniciar el traslado de fecha.") {
            db.runTransaction { tx ->
                val snapshot = tx.get(drawRef)
                val latest = snapshot.data?.let { drawFromMap(drawId, it) }
                    ?: throw StoreException("Sorteo no encontrado: $drawId")
                val fromDay = latest.saleTransferFromDay
                val pendingToDay = latest.saleTransferToDay
                if ((fromDay == null) != (pendingToDay == null)) {
                    throw StoreException("El traslado quedó incompleto. Contacta al administrador.")
                }
                val plan = if (fromDay != null && pendingToDay != null) {
                    if (pendingToDay != targetDay) throw StoreException("Hay otro traslado pendiente para este sorteo.")
                    planSalesDateTransfer(latest, fromDay, pendingToDay, panamaDay(), allowPastTarget = true)
                } else {
                    val activeDay = latest.currentDrawDay()
                        ?: throw StoreException("No hay una fecha de sorteo en curso para trasladar.")
                    if (!latest.isActive) throw StoreException("Activa el sorteo antes de trasladar sus ventas.")
                    if (latest.results.orEmpty().isNotEmpty()) {
                        throw StoreException("Quita primero los resultados de la fecha en curso.")
                    }
                    planSalesDateTransfer(latest, activeDay, targetDay, panamaDay())
                }
                val sourcePeriodRef = db.collection("drawPeriods").document(plan.fromDay.toString())
                val targetPeriodRef = db.collection("drawPeriods").document(plan.toDay.toString())
                val sourcePeriod = tx.get(sourcePeriodRef)
                val targetPeriod = tx.get(targetPeriodRef)
                if ((sourcePeriod.get("results") as? List<*>)?.isNotEmpty() == true ||
                    (targetPeriod.get("results") as? List<*>)?.isNotEmpty() == true
                ) {
                    throw StoreException("No se pueden trasladar ventas de una fecha con resultados registrados.")
                }
                if (fromDay == null) {
                    if (latest.currentDrawDay() != plan.fromDay) {
                        throw StoreException("La fecha del sorteo cambió. Vuelve a intentarlo.")
                    }
                    val window = latest.windowFor(plan.fromDay)
                    tx.update(
                        drawRef,
                        mapOf(
                            "saleTransferFromDay" to plan.fromDay,
                            "saleTransferToDay" to plan.toDay,
                            "saleTransferStartAt" to window.start,
                            "saleTransferEndAt" to window.end,
                        ),
                    )
                }
                latest to plan
            }.await()
        }
        val (draw, plan) = prepared
        draws = draws.map { current ->
            if (current.id == drawId) {
                current.copy(
                    saleTransferFromDay = plan.fromDay,
                    saleTransferToDay = plan.toDay,
                    saleTransferStartAt = draw.windowFor(plan.fromDay).start,
                    saleTransferEndAt = draw.windowFor(plan.fromDay).end,
                )
            } else current
        }
        val window = draw.windowFor(plan.fromDay)
        val ticketQuery = db.collection("tickets")
            .whereGreaterThanOrEqualTo("timestamp", window.start)
            .whereLessThan("timestamp", window.end)

        val sourcePeriodTickets = guarded("No se pudieron consultar las ventas de la fecha.") {
            ticketQuery.get(Source.SERVER).await().documents.filter { document ->
                val ticket = document.data?.let { ticketFromMap(document.id, it) } ?: return@filter false
                (drawId in ticket.drawIds || ticket.drawId == drawId) &&
                    (ticket.drawDay == null || ticket.drawDay == plan.fromDay || ticket.drawDay == plan.toDay)
            }
        }
        val sourceTickets = sourcePeriodTickets.filter { document ->
            val ticket = document.data?.let { ticketFromMap(document.id, it) } ?: return@filter false
            ticket.drawDay == null || ticket.drawDay == plan.fromDay
        }
        sourceTickets.chunked(400).forEach { chunk ->
            guarded("No se pudieron trasladar todas las ventas. Vuelve a intentar para completar el proceso.") {
                val batch = db.batch()
                chunk.forEach { document ->
                    batch.update(document.reference, "drawDay", plan.toDay)
                }
                batch.commit().await()
            }
        }

        val remainingTickets = guarded("No se pudo verificar el traslado de las ventas.") {
            ticketQuery.get(Source.SERVER).await().documents.any { document ->
                val ticket = document.data?.let { ticketFromMap(document.id, it) } ?: return@any false
                (drawId in ticket.drawIds || ticket.drawId == drawId) &&
                    (ticket.drawDay == null || ticket.drawDay == plan.fromDay)
            }
        }
        if (remainingTickets) {
            throw StoreException("Quedan ventas pendientes de trasladar. Vuelve a intentar.")
        }

        val completedPlan = guarded("Las ventas se trasladaron, pero no se pudo finalizar el calendario. Vuelve a intentar.") {
            db.runTransaction<SalesDateTransferPlan> { tx ->
                val currentSnapshot = tx.get(drawRef)
                val current = currentSnapshot.data?.let { drawFromMap(drawId, it) }
                    ?: throw StoreException("Sorteo no encontrado: $drawId")
                if (current.saleTransferFromDay != plan.fromDay || current.saleTransferToDay != plan.toDay) {
                    throw StoreException("El traslado cambió mientras se procesaba. Vuelve a intentar.")
                }
                val finalPlan = planSalesDateTransfer(current, plan.fromDay, plan.toDay, panamaDay(), allowPastTarget = true)
                val periods = db.collection("drawPeriods")
                val sourcePeriodRef = periods.document(plan.fromDay.toString())
                val targetPeriodRef = periods.document(plan.toDay.toString())
                val sourcePeriod = tx.get(sourcePeriodRef)
                val targetPeriod = tx.get(targetPeriodRef)
                val counters = db.collection(SALE_COUNTERS_COLLECTION)
                val sourceDate = java.time.LocalDate.ofEpochDay(plan.fromDay).toString()
                val targetDate = java.time.LocalDate.ofEpochDay(plan.toDay).toString()
                val sourceCounterRef = counters.document(saleCounterId(drawId, sourceDate))
                val targetCounterRef = counters.document(saleCounterId(drawId, targetDate))
                val sourceCounter = tx.get(sourceCounterRef)
                val targetCounter = tx.get(targetCounterRef)
                val privateRef = db.collection("drawAdminSettings").document(drawId)
                val privateSettings = tx.get(privateRef)
                if ((sourcePeriod.get("results") as? List<*>)?.isNotEmpty() == true ||
                    (targetPeriod.get("results") as? List<*>)?.isNotEmpty() == true
                ) {
                    throw StoreException("No se pueden trasladar ventas de una fecha con resultados registrados.")
                }

                tx.update(
                    drawRef,
                    mapOf(
                        "scheduleDays" to finalPlan.scheduleDays,
                        "scheduleStart" to finalPlan.scheduleStart,
                        "saleTransferFromDay" to FieldValue.delete(),
                        "saleTransferToDay" to FieldValue.delete(),
                        "saleTransferStartAt" to FieldValue.delete(),
                        "saleTransferEndAt" to FieldValue.delete(),
                    ),
                )
                tx.delete(sourcePeriodRef)
                tx.set(
                    targetPeriodRef,
                    mapOf(
                        "drawId" to drawId,
                        "drawDay" to plan.toDay,
                        "drawName" to current.name,
                        "drawTime" to current.drawTime,
                        "startAt" to finalPlan.scheduleStart,
                        "endAt" to panamaMidnight(plan.toDay + 1),
                    ),
                    SetOptions.merge(),
                )
                if (sourceCounter.exists() || targetCounter.exists()) {
                    val usage = saleUsageFromCounter(sourceCounter.data) + saleUsageFromCounter(targetCounter.data)
                    tx.set(
                        targetCounterRef,
                        mapOf(
                            "drawId" to drawId,
                            "businessDate" to targetDate,
                            "numbers" to usage.byNumber.mapValues { (_, pieces) -> firestoreNumber(pieces) },
                        ),
                    )
                    tx.delete(sourceCounterRef)
                }
                if (privateSettings.exists() && (privateSettings.get("baselineDay") as? Number)?.toLong() == plan.fromDay) {
                    tx.update(privateRef, "baselineDay", plan.toDay)
                }
                finalPlan
            }.await()
        }
        draws = draws.map { current ->
            if (current.id == drawId) {
                current.copy(
                    scheduleDays = completedPlan.scheduleDays,
                    scheduleStart = completedPlan.scheduleStart,
                    saleTransferFromDay = null,
                    saleTransferToDay = null,
                    saleTransferStartAt = null,
                    saleTransferEndAt = null,
                )
            } else current
        }
        return sourcePeriodTickets.size
    }

    // Older releases stored the default beside the private cuts. Move only the default once.
    private fun migrateLegacyThreshold(privateRef: DocumentReference) {
        val drawRef = db.collection("draws").document(privateRef.id)
        db.runTransaction<Unit> { tx ->
            val threshold = tx.get(privateRef).getDouble("excessThreshold")
            if (threshold != null) {
                val draw = tx.get(drawRef)
                if (draw.exists()) {
                    if (!draw.contains(REPORT_THRESHOLD_FIELD)) tx.update(drawRef, REPORT_THRESHOLD_FIELD, threshold)
                    tx.update(privateRef, "excessThreshold", FieldValue.delete())
                }
            }
        }.addOnFailureListener { Log.w(TAG, "No se pudo migrar el umbral del sorteo ${privateRef.id}", it) }
    }

    suspend fun updateExcessThreshold(drawId: String, threshold: Double?) {
        requireAdmin()
        if (threshold != null && (!threshold.isFinite() || threshold < 0)) {
            throw StoreException("Introduce una cantidad válida mayor o igual a cero.")
        }
        if (auth.currentUser == null) throw StoreException("Inicia sesión para guardar.")
        val value: Any? = threshold?.let(::firestoreNumber)
        guarded("No se pudo guardar. Inténtalo de nuevo.") {
            db.collection("draws").document(drawId).update(mapOf(REPORT_THRESHOLD_FIELD to value)).await()
        }
    }

    /** Port of StatsDrawCard.handleRegisterExcessBaseline: stores the current counts of [reportScope]. */
    suspend fun registerExcessBaseline(drawId: String, reportScope: String, salesByNumber: Map<String, Double>) {
        requireAdmin()
        val draw = draws.firstOrNull { it.id == drawId } ?: throw StoreException("Sorteo no encontrado: $drawId")
        val counts = salesByNumber.mapValues { (_, pieces) -> toFixed2(pieces) }
        val baseline = (draw.excessBaseline ?: emptyMap()) + (reportScope to counts)
        val value: Any = baseline.mapValues { (_, scopeCounts) -> scopeCounts.mapValues { (_, pieces) -> firestoreNumber(pieces) } }
        guarded("No se pudo registrar el corte.") {
            db.collection("drawAdminSettings").document(drawId).set(
                mapOf("excessBaseline" to value, "baselineDay" to draw.currentDrawDay()),
                SetOptions.mergeFields("excessBaseline", "baselineDay"),
            ).await()
        }
    }

    // ---------------------------------------------------------------------
    // Ticket actions
    // ---------------------------------------------------------------------

    /** Port of useStore.addTicket; returns the saved ticket (timestamp, totals, commission, sellerId...). */
    suspend fun addTicket(ticket: Ticket): Ticket {
        val user = requireActiveUser()
        validateSaleGroups(ticket.drawIds, normalizeTicketDrawEntries(ticket))
        requireOpenSaleDraws(ticket.drawIds, draws)
        val now = ServerTime.now()
        val draw = draws.first { it.id == ticket.drawIds.single() }
        val day = draw.currentDrawDay(panamaDay(now))
        if (draw.scheduleDays != null && (day == null || activeDrawDay != day)) {
            checkBusinessDayChange()
            throw StoreException("Cambió la fecha del sorteo. Revisa la jugada antes de confirmar.")
        }
        val finalTicket = prepareNewTicket(ticket.copy(commissionRateApplied = user.commission, drawDay = day), user, user.id, now)
        commitTicketWithSaleLimits(user.id, previous = null, next = finalTicket, ticketId = finalTicket.id, failedMessage = SALE_FAILED_MESSAGE)
        if (currentUser?.id == user.id && ticketWindow?.include(finalTicket) != null) {
            tickets = (listOf(finalTicket) + tickets.filterNot { it.id == finalTicket.id }).sortedByDescending { it.timestamp }
        }
        return finalTicket
    }

    /**
     * Port of useStore.updateTicket. Kotlin has no `Partial<Ticket>`: [ticket] is the existing ticket with the
     * edited fields applied (drawEntries, drawIds, drawNames, customerName...). Only the draws in [editingDrawIds]
     * (default: the store's [editingDrawIds], else `ticket.drawIds`) are replaced. Clears [editingDrawIds].
     */
    suspend fun updateTicket(id: String, ticket: Ticket, editingDrawIds: List<String>? = this.editingDrawIds): Ticket {
        val user = requireActiveUser()
        val existing = tickets.firstOrNull { it.id == id } ?: throw StoreException("Ticket no encontrado: $id")
        if (user.role != UserRole.CEO && existing.userId != user.id) throw StoreException("No puedes modificar tickets de otro vendedor.")
        val merged = ticket.copy(id = id, drawDay = existing.drawDay, timestamp = existing.timestamp)
        val requested = editingDrawIds ?: merged.drawIds
        validateSaleGroups(requested, normalizeTicketDrawEntries(merged))
        requireOpenSaleDraws((existing.drawIds + requested).distinct(), draws)
        val fallbackRate = currentUser?.commission ?: settings.commissionRate
        val finalTicket = prepareUpdatedTicket(existing, merged, requested, draws.associateBy { it.id }, settings, fallbackRate)
        commitTicketWithSaleLimits(
            existing.userId ?: user.id,
            previous = existing,
            next = finalTicket,
            ticketId = id,
            failedMessage = "No se pudo actualizar el ticket. Por favor, intente de nuevo.",
        )
        tickets = tickets.map { if (it.id == id) finalTicket else it }
        this.editingDrawIds = null
        return tickets.firstOrNull { it.id == id } ?: finalTicket
    }

    /**
     * Port of useStore.deleteTicket: removes the plays of [drawIds] (all draws when null). The document is deleted
     * when no draw remains, otherwise it is overwritten with the remaining draws.
     */
    suspend fun deleteTicket(id: String, drawIds: List<String>? = null): DeleteTicketResult {
        val user = requireActiveUser()
        val ticket = tickets.firstOrNull { it.id == id } ?: return DeleteTicketResult(false, emptyList(), emptyList())
        if (user.role != UserRole.CEO && ticket.userId != user.id) throw StoreException("No puedes eliminar tickets de otro vendedor.")
        requireOpenSaleDraws(drawIds ?: ticket.drawIds.ifEmpty { listOfNotNull(ticket.drawId) }, draws)
        val fallbackRate = currentUser?.commission ?: settings.commissionRate
        val removal = prepareTicketDrawRemoval(ticket, drawIds, draws.associateBy { it.id }, settings, fallbackRate)
        commitTicketWithSaleLimits(
            ticket.userId ?: user.id,
            previous = ticket,
            next = if (removal.deleted) null else removal.ticket,
            ticketId = id,
            failedMessage = "No se pudo eliminar el ticket. Intenta de nuevo.",
        )
        tickets = if (removal.deleted) tickets.filterNot { it.id == id } else tickets.map { if (it.id == id) removal.ticket else it }
        if (!removal.deleted) recalculatePrizes(listOf(id))
        return DeleteTicketResult(removal.deleted, removal.removedDrawIds, removal.preservedDrawIds)
    }

    // ---------------------------------------------------------------------
    // Límites de venta de chance (piezas por sorteo y día comercial)
    // ---------------------------------------------------------------------

    /** Límites del dueño del ticket: su límite individual o el global por vendedor. */
    private fun saleLimitsOf(ownerId: String): SaleLimits {
        val user = currentUser
        val profile = if (user?.id == ownerId) user else users.firstOrNull { it.id == ownerId }
        return sellerSaleLimits(settings.saleLimits, profile?.saleLimits)
    }

    private val ticketsLoaded: Boolean get() = currentUser != null && ticketsLoadedFor == currentUser?.id

    /** Uso general sin [excluded]: el Admin suma sus tickets en vivo; el vendedor usa la caché del contador. */
    private fun sharedSaleUsage(drawId: String, businessDate: String, excluded: Ticket?): SaleUsage {
        if (currentUser?.role == UserRole.CEO) {
            return saleUsageFromTickets(tickets, drawId, businessDate, excludedTicketId = excluded?.id)
        }
        val counter = sharedSaleCounters[saleCounterId(drawId, businessDate)] ?: return SaleUsage()
        return (counter - (excluded?.let { ticketSaleUsage(it, drawId) } ?: SaleUsage())).clampedAtZero()
    }

    private class DraftSaleContext(
        val proposed: SaleUsage,
        val previous: SaleUsage,
        val sellerUsed: SaleUsage,
        val sellerLimits: SaleLimits,
        val sharedUsed: SaleUsage,
        val sharedLimits: SaleLimits,
    )

    /** Null cuando no hay ningún límite activo para el dueño del borrador. */
    private fun draftSaleContext(drawId: String, entries: List<Entry>, editing: Ticket?): DraftSaleContext? {
        val user = currentUser ?: return null
        val stored = editing?.let { ticket -> tickets.firstOrNull { it.id == ticket.id } ?: ticket }
        val ownerId = stored?.userId ?: user.id
        val sellerLimits = saleLimitsOf(ownerId)
        val sharedLimits = settings.saleLimits.shared
        if (!sellerLimits.isActive && !sharedLimits.isActive) return null
        val businessDate = stored?.reportingDate() ?: draws.firstOrNull { it.id == drawId }?.reportingDate() ?: getBusinessDate()
        return DraftSaleContext(
            proposed = saleUsageOf(entries),
            previous = stored?.let { ticketSaleUsage(it, drawId) } ?: SaleUsage(),
            sellerUsed = if (sellerLimits.isActive) {
                saleUsageFromTickets(tickets, drawId, businessDate, ownerId, excludedTicketId = stored?.id)
            } else {
                SaleUsage()
            },
            sellerLimits = sellerLimits,
            sharedUsed = if (sharedLimits.isActive) sharedSaleUsage(drawId, businessDate, stored) else SaleUsage(),
            sharedLimits = sharedLimits,
        )
    }

    /** Valida el borrador de Ventas sin leer Firestore; al guardar se vuelve a validar. */
    fun checkDraftSaleLimits(drawId: String, entries: List<Entry>, editing: Ticket? = editingTicket): BetLimitValidation {
        val context = draftSaleContext(drawId, entries, editing) ?: return BetLimitValidation(true)
        if (context.sellerLimits.isActive && !ticketsLoaded) return BetLimitValidation(false, SALES_LOADING_MESSAGE)
        return evaluateSaleLimits(
            context.proposed,
            context.previous,
            context.sellerUsed,
            context.sellerLimits,
            context.sharedUsed,
            context.sharedLimits,
        )
    }

    /** Piezas que aún se pueden agregar a [number] en el borrador; null = sin límite o ventas cargando. */
    fun remainingSalePieces(drawId: String, number: String, entries: List<Entry>, editing: Ticket? = editingTicket): Double? {
        val context = draftSaleContext(drawId, entries, editing) ?: return null
        if (context.sellerLimits.isActive && !ticketsLoaded) return null
        return availableSalePieces(
            number,
            context.sellerUsed + context.proposed,
            context.sellerLimits,
            context.sharedUsed + context.proposed,
            context.sharedLimits,
        )
    }

    /** Refresca la caché del contador general del día (1 lectura; solo vendedores con límite general activo). */
    suspend fun refreshSharedSaleCounter(drawId: String) {
        val user = currentUser ?: return
        if (user.role == UserRole.CEO || !settings.saleLimits.shared.isActive) return
        val counterId = saleCounterId(drawId, draws.firstOrNull { it.id == drawId }?.reportingDate() ?: getBusinessDate())
        try {
            val snapshot = db.collection(SALE_COUNTERS_COLLECTION).document(counterId).get().await()
            if (currentUser?.id == user.id) sharedSaleCounters = sharedSaleCounters + (counterId to saleUsageFromCounter(snapshot.data))
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.w(TAG, "No se pudo leer el contador de ventas $counterId", error)
        }
    }

    /** Guarda gameSettings/general.saleLimits; con límite general activo reconstruye los contadores del día. */
    suspend fun updateSaleLimits(limits: SaleLimitSettings) {
        requireAdmin()
        val counters = if (limits.shared.isActive) {
            if (!ticketsLoaded) throw StoreException(SALES_LOADING_MESSAGE)
            draws.associate { draw ->
                val date = draw.reportingDate()
                (draw.id to date) to saleUsageFromTickets(tickets, draw.id, date)
            }
        } else {
            emptyMap()
        }
        guarded("No se pudieron guardar los límites de venta.") {
            val batch = db.batch()
            batch.set(
                db.collection("gameSettings").document("general"),
                mapOf("saleLimits" to limits.toFirestore()),
                SetOptions.merge(),
            )
            counters.forEach { (key, usage) ->
                val (drawId, businessDate) = key
                batch.set(
                    db.collection(SALE_COUNTERS_COLLECTION).document(saleCounterId(drawId, businessDate)),
                    mapOf(
                        "drawId" to drawId,
                        "businessDate" to businessDate,
                        "numbers" to usage.byNumber.mapValues { (_, pieces) -> firestoreNumber(pieces) },
                    ),
                )
            }
            batch.commit().await()
        }
        settings = settings.copy(saleLimits = limits)
    }

    private class TicketLimitCheck(val drawId: String, val businessDate: String, val proposed: SaleUsage, val previous: SaleUsage)

    private class SharedLimitResult(val counters: Map<String, SaleUsage>, val failure: BetLimitValidation?)

    /**
     * Escribe [next] en tickets/[ticketId] (o borra el documento si es null). Si la operación suma piezas se validan
     * los límites: los del vendedor con sus tickets en memoria (0 lecturas) y el general dentro de una transacción
     * que lee el contador. Mientras el límite general está activo, `saleCounters` se actualiza en el mismo commit.
     */
    private suspend fun commitTicketWithSaleLimits(
        ownerId: String,
        previous: Ticket?,
        next: Ticket?,
        ticketId: String,
        failedMessage: String,
    ) {
        val sellerLimits = saleLimitsOf(ownerId)
        val sharedLimits = settings.saleLimits.shared
        val checks = next?.let { ticket ->
            val businessDate = ticket.reportingDate()
            val sameDayPrevious = previous?.takeIf { it.reportingDate() == businessDate }
            normalizeTicketDrawEntries(ticket).map { it.drawId }.distinct().map { drawId ->
                TicketLimitCheck(
                    drawId,
                    businessDate,
                    proposed = ticketSaleUsage(ticket, drawId),
                    previous = sameDayPrevious?.let { ticketSaleUsage(it, drawId) } ?: SaleUsage(),
                )
            }.filter { it.proposed.increasesOver(it.previous) }
        }.orEmpty()

        if (sellerLimits.isActive && checks.isNotEmpty()) {
            if (!ticketsLoaded) throw StoreException(SALES_LOADING_MESSAGE)
            checks.forEach { check ->
                val used = saleUsageFromTickets(tickets, check.drawId, check.businessDate, ownerId, excludedTicketId = ticketId)
                val validation = evaluateSaleLimits(check.proposed, check.previous, used, sellerLimits, SaleUsage(), SaleLimits())
                if (!validation.success) throw StoreException(validation.message ?: SALE_LIMIT_MESSAGE)
            }
        }
        if (auth.currentUser == null) throw StoreException("Inicia sesión antes de guardar la venta.")
        val ticketRef = db.collection("tickets").document(ticketId)
        val ticketData = next?.let { nonNullValues(it.toFirestore()) }
        val deltas = if (sharedLimits.isActive) saleCounterDeltas(previous, next) else emptyList()
        val sharedChecks = if (sharedLimits.isActive) checks else emptyList()
        val counterRef = { counterId: String -> db.collection(SALE_COUNTERS_COLLECTION).document(counterId) }

        val readCounters: Map<String, SaleUsage> = guarded(failedMessage, SALE_DENIED_MESSAGE) {
            if (sharedChecks.isEmpty()) {
                val batch = db.batch()
                if (ticketData == null) batch.delete(ticketRef) else batch.set(ticketRef, ticketData)
                deltas.forEach { batch.set(counterRef(it.counterId), saleCounterIncrement(it), SetOptions.merge()) }
                batch.commit().await()
                emptyMap<String, SaleUsage>()
            } else {
                val result = db.runTransaction { transaction ->
                    val counters = sharedChecks.map { saleCounterId(it.drawId, it.businessDate) }.distinct()
                        .associateWith { counterId -> saleUsageFromCounter(transaction.get(counterRef(counterId)).data) }
                    val failure = sharedChecks.firstNotNullOfOrNull { check ->
                        val counter = counters[saleCounterId(check.drawId, check.businessDate)] ?: SaleUsage()
                        val used = (counter - check.previous).clampedAtZero()
                        evaluateSaleLimits(check.proposed, check.previous, SaleUsage(), SaleLimits(), used, sharedLimits)
                            .takeUnless { it.success }
                    }
                    if (failure == null) {
                        if (ticketData == null) transaction.delete(ticketRef) else transaction.set(ticketRef, ticketData)
                        deltas.forEach { transaction.set(counterRef(it.counterId), saleCounterIncrement(it), SetOptions.merge()) }
                    }
                    SharedLimitResult(counters, failure)
                }.await()
                result.failure?.let { failure ->
                    if (currentUser?.role != UserRole.CEO) sharedSaleCounters = sharedSaleCounters + result.counters
                    throw StoreException(failure.message ?: SALE_LIMIT_MESSAGE)
                }
                result.counters
            }
        }

        if (deltas.isNotEmpty() && currentUser?.role != UserRole.CEO) {
            val cache = sharedSaleCounters.toMutableMap()
            deltas.forEach { delta ->
                val base = readCounters[delta.counterId] ?: cache[delta.counterId] ?: return@forEach
                cache[delta.counterId] = (base + delta.usage).clampedAtZero()
            }
            sharedSaleCounters = cache
        }
    }

    /** `set(merge)` que suma [delta] a `numbers.{NN}` con FieldValue.increment (funciona aunque el documento no exista). */
    private fun saleCounterIncrement(delta: SaleCounterDelta): Map<String, Any> = mapOf(
        "drawId" to delta.drawId,
        "businessDate" to delta.businessDate,
        "numbers" to delta.usage.byNumber.mapValues { (_, pieces) ->
            if (pieces % 1.0 == 0.0) FieldValue.increment(pieces.toLong()) else FieldValue.increment(pieces)
        },
    )

    /**
     * Port of the `validateTicketBetLimits` Cloud Function, executed locally (no firebase-functions dependency):
     * fixed limit [SERVER_BET_LIMIT] per draw/type/number summing the tickets of every user sold today.
     * Totals come from a server query; when the rules deny it, the tickets loaded in the store are used.
     */
    suspend fun validateTicketBetLimits(bets: List<BetLimitRequest>, excludedTicketId: String? = null): BetLimitValidation {
        if (auth.currentUser == null) throw StoreException("Debes iniciar sesión para validar la jugada.")
        val businessDate = getBusinessDate()
        val proposed = parseRequestedBets(bets)
        if (proposed.isEmpty()) return BetLimitValidation(true)
        if (proposed.size > BET_LIMIT_BATCH) {
            throw StoreException("El ticket supera el máximo de combinaciones por operación.")
        }
        val drawIds = proposed.keys.map { it.substringBefore("|") }.distinct()
        val totals = currentTicketBetTotals(drawIds, businessDate, excludedTicketId)
        return evaluateBetLimits(proposed, totals)
    }

    /**
     * Port of SalesPanel.validateDraftBetLimits: never throws; returns the message to show when the sale must be
     * blocked. Only PALÉ / BILLETE plays are validated (CHANCE-only drafts are always allowed).
     */
    suspend fun validateDraftBetLimits(
        entryMap: Map<String, List<Entry>>,
        drawIds: List<String>,
        excludedTicketId: String? = editingTicket?.id,
    ): BetLimitValidation {
        val requests = buildBetLimitRequests(entryMap, drawIds)
        if (requests.isEmpty()) return BetLimitValidation(true)
        return try {
            val validation = validateTicketBetLimits(requests, excludedTicketId)
            if (validation.success) validation
            else BetLimitValidation(false, validation.message ?: "La combinación alcanzó el límite permitido para este sorteo.")
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.e(TAG, "Error al validar el límite de la combinación", error)
            BetLimitValidation(false, (error as? StoreException)?.message ?: "No se pudo verificar el límite. Intenta de nuevo.")
        }
    }

    private suspend fun currentTicketBetTotals(
        drawIds: List<String>,
        businessDate: String,
        excludedTicketId: String?,
    ): Map<String, Double> {
        val cutoff = LocalDateCutoff.startOf(businessDate)
        return try {
            val documents = coroutineScope {
                drawIds.map { drawId ->
                    async {
                        val byDrawIds = db.collection("tickets")
                            .whereArrayContains("drawIds", drawId)
                            .whereGreaterThanOrEqualTo("timestamp", cutoff)
                            .orderBy("timestamp", Query.Direction.DESCENDING)
                            .get(Source.SERVER)
                        val byLegacyDrawId = db.collection("tickets")
                            .whereEqualTo("drawId", drawId)
                            .whereGreaterThanOrEqualTo("timestamp", cutoff)
                            .orderBy("timestamp", Query.Direction.DESCENDING)
                            .get(Source.SERVER)
                        byDrawIds.await().documents + byLegacyDrawId.await().documents
                    }
                }.awaitAll().flatten()
            }
            val unique = LinkedHashMap<String, Ticket>()
            documents.forEach { document ->
                if (document.id == excludedTicketId) return@forEach
                ticketFromMap(document.id, document.data ?: emptyMap())?.let { unique[document.id] = it }
            }
            totalsFromTickets(unique.values, businessDate, cutoff)
        } catch (error: CancellationException) {
            throw error
        } catch (error: FirebaseFirestoreException) {
            if (error.code != FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                Log.e(TAG, "Bet limit query failed", error)
                throw StoreException("No se pudo verificar el límite. Intenta de nuevo.", error)
            }
            Log.w(TAG, "Bet limit query denied; using loaded tickets", error)
            totalsFromTickets(tickets.filter { it.id != excludedTicketId }, businessDate, cutoff)
        }
    }

    /** Port of WinnersPage.handleTicketQr: looks up a scanned ticket (live or archived) on the server. */
    suspend fun lookupScannedTicket(rawValue: String): ScannedTicket {
        val ticketId = getTicketIdFromQr(rawValue)
            ?: throw StoreException("El código QR no contiene un identificador de ticket válido.")
        val user = currentUser ?: throw StoreException("Inicia sesión para consultar el ticket.")

        val (live, archiveDocuments) = try {
            coroutineScope {
                val archiveCollection = db.collection("archiveRecords").whereEqualTo("ticketId", ticketId)
                val archiveQuery = if (user.role == UserRole.CEO) archiveCollection else archiveCollection.whereEqualTo("userId", user.id)
                val live = async {
                    if (user.role == UserRole.CEO) {
                        db.collection("tickets").document(ticketId).get(Source.SERVER).await()
                            .takeIf { it.exists() }
                    } else {
                        db.collection("tickets").whereEqualTo("userId", user.id)
                            .whereEqualTo("id", ticketId)
                            .get(Source.SERVER).await().documents.firstOrNull()
                    }?.let { DocumentData(it.id, it.data ?: emptyMap()) }
                }
                val archives = async { archiveQuery.get(Source.SERVER).await().documents }
                live.await() to archives.await()
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.e(TAG, "Error al consultar el ticket escaneado", error)
            if (error is FirebaseFirestoreException && error.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                throw StoreException("No tienes permiso para consultar este ticket.", error)
            }
            throw StoreException("No se pudo validar el ticket. Comprueba tu conexión e intenta de nuevo.", error)
        }

        val archives = archiveDocuments.map { DocumentData(it.id, it.data ?: emptyMap()) }
        if (live != null && user.role != UserRole.CEO && live.data["userId"] != user.id) {
            throw StoreException("No tienes permiso para consultar este ticket.")
        }
        val now = ServerTime.now()
        val today = panamaDay(now)
        val scanned = resolveScannedTicket(ticketId, live, archives, getBusinessDate(now), today)
        if (live == null) return scanned
        val ticket = scanned.ticket
        val active = salesWindow(draws, now)?.include(ticket)
        if (active?.drawDay != null) return scanned.copy(ticket = active, useStoredPrizes = false)
        val period = guarded("No se pudo consultar la fecha archivada del ticket.") {
            val periods = db.collection("drawPeriods")
            if (ticket.drawDay != null) periods.document(ticket.drawDay.toString()).get(Source.SERVER).await().data
            else periods.whereLessThanOrEqualTo("startAt", ticket.timestamp).orderBy("startAt", Query.Direction.DESCENDING)
                .limit(1).get(Source.SERVER).await().documents.firstOrNull()?.data
        } ?: return scanned
        val day = asLong(period["drawDay"]) ?: return scanned
        val id = period["drawId"] as? String ?: return scanned
        if (id !in ticket.drawIds || ticket.timestamp !in (asLong(period["startAt"]) ?: return scanned) until (asLong(period["endAt"]) ?: return scanned)) return scanned
        val snapshot = asMap(period["drawSnapshot"])?.let { drawFromMap(id, it) } ?: Draw(
            id = id, name = asString(period["drawName"]).orEmpty(), drawTime = asString(period["drawTime"]).orEmpty(),
            results = asList(period["results"])?.filterIsInstance<String>(),
        )
        val dated = ticket.copy(drawDay = day)
        val historical = asMap(period["prizeSettings"])?.let {
            recalculateTicketPrizes(dated, mapOf(id to snapshot), AppSettings().mergeGeneral(it))
        } ?: dated
        return scanned.copy(ticket = historical, drawSnapshots = listOf(snapshot), useStoredPrizes = day < today)
    }

    // ---------------------------------------------------------------------
    // User actions
    // ---------------------------------------------------------------------

    /**
     * Port of UsersSettingsSection.handleCreateUser: validates like the web, creates the Firebase Auth account
     * with a temporary secondary FirebaseApp (so the CEO stays signed in) and writes users/{uid}.
     * [commissionPercent] is the integer percentage typed by the user ("25").
     */
    suspend fun createUser(
        name: String,
        username: String,
        password: String,
        pin: String,
        commissionPercent: String,
        role: UserRole,
    ): AppUser {
        requireAdmin()
        val normalized = normalizeUsername(username)
        if (normalized == ADMIN_USERNAME || users.any { normalizeUsername(it.username) == normalized }) {
            throw StoreException("El nombre de usuario ya existe.")
        }
        val email = try {
            loginEmailForUsername(normalized, adminEmail)
        } catch (error: IllegalArgumentException) {
            throw StoreException(error.message ?: "Nombre de usuario inválido.", error)
        }
        if (pin.length != 4 || !DIGITS.matches(pin)) throw StoreException("El PIN debe contener exactamente 4 números.")
        if (!DIGITS.matches(commissionPercent) || BigInteger(commissionPercent) > BigInteger.valueOf(100)) {
            throw StoreException("La comisión debe ser un número entero entre 0 y 100.")
        }
        if (password == TEMPORARY_PASSWORD) throw StoreException("La contraseña temporal está reservada para recuperaciones con código. Elige otra.")
        if (password.length < 6) throw StoreException("La contraseña debe tener al menos 6 caracteres.")

        try {
            val uid = createLoginAccount(email, password)
            val newUser = AppUser(
                id = uid,
                name = name.trim(),
                username = normalized,
                email = email,
                role = role,
                status = "active",
                commission = commissionPercent.toInt() / 100.0,
                sellerId = generateSellerId(),
                pin = pin,
            )
            val data = nonNullValues(newUser.toFirestore()) + ("createdAt" to Timestamp.now())
            db.collection("users").document(uid).set(data).await()
            return newUser.copy(createdAt = System.currentTimeMillis())
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.e(TAG, "Error creating user", error)
            throw StoreException(
                when (error) {
                    is FirebaseAuthUserCollisionException -> "Este nombre de usuario ya está registrado en el sistema de autenticación."
                    is FirebaseFirestoreException -> firestoreErrorMessage(error, "Ocurrió un error desconocido al crear el usuario.")
                    is FirebaseNetworkException -> NETWORK_ERROR_MESSAGE
                    else -> error.message ?: "Ocurrió un error desconocido al crear el usuario."
                },
                error,
            )
        }
    }

    private suspend fun createLoginAccount(email: String, password: String): String {
        val appName = "lottopro-user-provision-${System.currentTimeMillis()}"
        val secondaryApp = FirebaseApp.initializeApp(appContext, FirebaseApp.getInstance().options, appName)
        val secondaryAuth = FirebaseAuth.getInstance(secondaryApp)
        try {
            val result = secondaryAuth.createUserWithEmailAndPassword(email, password).await()
            return result.user?.uid ?: throw IllegalStateException("No se pudo crear la cuenta de acceso.")
        } finally {
            runCatching { secondaryAuth.signOut() }
            runCatching { secondaryApp.delete() }
        }
    }

    /** Port of useStore.addUser: writes users/{id} with a generated sellerId when missing. */
    suspend fun addUser(user: AppUser): AppUser {
        requireAdmin()
        val newUser = user.copy(sellerId = user.sellerId?.takeIf { it.isNotEmpty() } ?: generateSellerId())
        users = users.filterNot { it.id == newUser.id } + newUser
        if (auth.currentUser != null) {
            guarded("No se pudo guardar el usuario.") {
                db.collection("users").document(newUser.id).set(nonNullValues(newUser.toFirestore())).await()
            }
        }
        return newUser
    }

    /**
     * Port of useStore.updateUser: updateDoc users/{id} with [changes] (AppUser field names, e.g. name, pin,
     * commission as a 0..1 fraction, role, status). A new commission is re-applied to every ticket, archive record
     * and daily archive of the user. Deactivating yourself signs you out.
     */
    suspend fun updateUser(id: String, changes: Map<String, Any?>) {
        val actor = requireActiveUser()
        if (actor.role != UserRole.CEO && (id != actor.id || changes.keys.any { it !in setOf("name", "pin") })) {
            throw StoreException("Solo puedes modificar tu nombre y PIN.")
        }
        val commission = (changes["commission"] as? Number)?.toDouble()
        if (commission != null && (!commission.isFinite() || commission < 0 || commission > 1)) {
            throw StoreException("La comisión debe ser un porcentaje entre 0 y 100.")
        }
        guarded("No se pudieron guardar los cambios.") {
            db.collection("users").document(id).update(firestoreChanges(changes)).await()
        }

        users = users.map { user -> if (user.id == id) mergeUser(user, changes) else user }
        val current = currentUser
        if (current != null && current.id == id) {
            val updated = mergeUser(current, changes)
            if (changes["status"] == "inactive" && current.status == "active") {
                scope.launch { forceLogout("Tu cuenta ha sido desactivada. Contacta al administrador.") }
                currentUser = updated
            } else {
                applyCurrentUser(updated)
            }
        }

        if (commission != null) {
            try {
                recalculateUserCommissions(id, commission)
                tickets = tickets.map { ticket ->
                    if (ticket.userId == id) {
                        ticket.copy(commission = toFixed2(ticket.total * commission), commissionRateApplied = commission)
                    } else {
                        ticket
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.e(TAG, "Commission recalculation failed for user $id", error)
                throw StoreException(
                    "El perfil se guardó, pero no se pudieron recalcular todas las comisiones. Guarda nuevamente el mismo porcentaje para reintentar.",
                    error,
                )
            }
        }
    }

    /** Port of UsersSettingsSection.toggleUserStatus (updateDoc {status}). */
    suspend fun toggleUserStatus(user: AppUser) {
        requireAdmin()
        val newStatus = if (user.status == "active") "inactive" else "active"
        guarded("No se pudo cambiar el estado del usuario.") {
            db.collection("users").document(user.id).update("status", newStatus).await()
        }
    }

    /** Deletes users/{id} only; the Firebase Auth account remains (same as the web). */
    suspend fun deleteUser(id: String) {
        requireAdmin()
        guarded("No se pudo eliminar el usuario.") {
            db.collection("users").document(id).delete().await()
        }
        users = users.filterNot { it.id == id }
    }

    private fun mergeUser(user: AppUser, changes: Map<String, Any?>): AppUser =
        appUserFromMap(user.id, mergeChanges(user.toFirestore(), changes)) ?: user

    private suspend fun recalculateUserCommissions(userId: String, rate: Double) {
        val (ticketDocs, recordDocs, archiveDocs) = coroutineScope {
            val ticketsQuery = async { db.collection("tickets").whereEqualTo("userId", userId).get().await().documents }
            val recordsQuery = async { db.collection("archiveRecords").whereEqualTo("userId", userId).get().await().documents }
            val archivesQuery = async { db.collection("archivesDaily").whereEqualTo("userId", userId).get().await().documents }
            Triple(ticketsQuery.await(), recordsQuery.await(), archivesQuery.await())
        }
        val rateValue = firestoreNumber(rate)

        val writes = mutableListOf<Pair<DocumentReference, Map<String, Any>>>()
        ticketDocs.forEach { ticketDoc ->
            val total = asDouble(ticketDoc.get("total")) ?: 0.0
            writes += ticketDoc.reference to mapOf(
                "commission" to firestoreNumber(toFixed2(total * rate)),
                "commissionRateApplied" to rateValue,
            )
        }

        val commissionByDateAndDraw = HashMap<String, HashMap<String, Double>>()
        recordDocs.forEach { recordDoc ->
            val record: Map<String, Any?> = recordDoc.data ?: emptyMap()
            val ticketSnapshot = asMap(record["ticketSnapshot"]) ?: emptyMap()
            val drawEntries = asList(record["drawEntries"]) ?: emptyList<Any?>()
            val date = record["businessDate"]?.toString().orEmpty()
            val ticketCommission = toFixed2((asDouble(ticketSnapshot["total"]) ?: 0.0) * rate)
            writes += recordDoc.reference to mapOf(
                "ticketSnapshot.commission" to firestoreNumber(ticketCommission),
                "ticketSnapshot.commissionRateApplied" to rateValue,
            )
            if (date.isEmpty()) return@forEach
            val commissionsByDraw = commissionByDateAndDraw.getOrPut(date) { HashMap() }
            drawEntries.forEach { item ->
                val group = asMap(item) ?: return@forEach
                val drawId = asString(group["drawId"])?.takeIf { it.isNotEmpty() } ?: return@forEach
                val sales = asDouble(group["subtotal"])
                    ?: (asList(group["entries"]) ?: emptyList<Any?>()).sumOf { entry -> asDouble(asMap(entry)?.get("amount")) ?: 0.0 }
                commissionsByDraw[drawId] = (commissionsByDraw[drawId] ?: 0.0) + toFixed2(sales * rate)
            }
        }
        commitUpdates(writes)

        val archiveWrites = archiveDocs.mapNotNull { archiveDoc ->
            val archive: Map<String, Any?> = archiveDoc.data ?: emptyMap()
            val commissionsByDraw = commissionByDateAndDraw[archive["businessDate"]?.toString().orEmpty()] ?: return@mapNotNull null
            val drawsList: List<Any?> = asList(archive["draws"])?.map { item ->
                val draw = asMap(item) ?: return@map item
                val drawId = asString(draw["drawId"])?.takeIf { it.isNotEmpty() } ?: asString(draw["id"])?.takeIf { it.isNotEmpty() }
                val drawCommission = drawId?.let { commissionsByDraw[it] }
                if (drawCommission == null) draw else draw + ("totalCommission" to firestoreNumber(toFixed2(drawCommission)))
            } ?: emptyList()
            val totalCommission = toFixed2(drawsList.sumOf { asDouble(asMap(it)?.get("totalCommission")) ?: 0.0 })
            val totals = asMap(archive["totals"]) ?: emptyMap()
            val totalSales = asDouble(totals["totalSales"]) ?: 0.0
            val totalPrizes = asDouble(totals["totalPrizes"]) ?: 0.0
            val newTotals = totals + mapOf(
                "totalCommission" to firestoreNumber(totalCommission),
                "totalUtility" to firestoreNumber(toFixed2(totalSales - totalCommission - totalPrizes)),
            )
            archiveDoc.reference to mapOf<String, Any>("draws" to drawsList, "totals" to newTotals)
        }
        commitUpdates(archiveWrites)
    }

    private suspend fun commitUpdates(writes: List<Pair<DocumentReference, Map<String, Any>>>) {
        writes.chunked(BATCH_SIZE).forEach { chunk ->
            val batch = db.batch()
            chunk.forEach { (ref, data) -> batch.update(ref, data) }
            batch.commit().await()
        }
    }

    // ---------------------------------------------------------------------
    // Settings / results / maintenance
    // ---------------------------------------------------------------------

    /** Writes every section: gameSettings/pale, gameSettings/billete and gameSettings/general (merge). */
    suspend fun updateSettings(newSettings: AppSettings) {
        updateSettings(
            pricePerTime = newSettings.pricePerTime,
            chancePrices = newSettings.chancePrices,
            commissionRate = newSettings.commissionRate,
            pale = newSettings.pale,
            billete = newSettings.billete,
        )
    }

    /** Port of useStore.updateSettings(Partial<AppSettings>): only the non-null sections are written. */
    suspend fun updateSettings(
        pricePerTime: Double? = null,
        chancePrices: List<ChancePrice>? = null,
        commissionRate: Double? = null,
        pale: PaleSettings? = null,
        billete: BilleteSettings? = null,
    ) {
        requireAdmin()
        settings = settings.copy(
            pricePerTime = pricePerTime ?: settings.pricePerTime,
            chancePrices = chancePrices ?: settings.chancePrices,
            commissionRate = commissionRate ?: settings.commissionRate,
            pale = pale ?: settings.pale,
            billete = billete ?: settings.billete,
        )
        if (auth.currentUser == null) return
        val general = buildMap<String, Any> {
            pricePerTime?.let { put("pricePerTime", firestoreNumber(it)) }
            chancePrices?.let { prices -> put("chancePrices", prices.map { nonNullValues(it.toFirestore()) }) }
            commissionRate?.let { put("commissionRate", firestoreNumber(it)) }
        }
        guarded("No se pudo guardar la configuración.") {
            val settingsRef = db.collection("gameSettings")
            val tasks = mutableListOf<Task<Void>>()
            pale?.let { tasks += settingsRef.document("pale").set(nonNullValues(it.toFirestore())) }
            billete?.let { tasks += settingsRef.document("billete").set(nonNullValues(it.toFirestore())) }
            if (general.isNotEmpty()) tasks += settingsRef.document("general").set(general, SetOptions.merge())
            tasks.forEach { it.await() }
        }
    }

    /** Port of useStore.setResults (CEO only); also rewrites the affected tickets with their new prizes. */
    suspend fun setResults(drawId: String, results: List<String>) {
        requireAdmin()
        val draw = draws.firstOrNull { it.id == drawId } ?: throw StoreException("Sorteo no encontrado: $drawId")
        if (draw.scheduleDays != null) {
            saveScheduledResults(draw, results)
            return
        }
        // Los resultados de un día anterior se guardan en el archivo antes de que los de hoy ocupen su lugar.
        if (drawId in staleResultDrawIds) tryArchiveResultsOf(drawId)

        val updated = draw.copy(results = results, resultsEnteredAt = ServerTime.now())
        guarded("No se pudieron guardar los resultados.") {
            db.collection("draws").document(drawId).update(mapOf("results" to results, "resultsEnteredAt" to updated.resultsEnteredAt)).await()
        }
        draws = draws.map { if (it.id == drawId) updated else it }
        recalculatePrizes()
        guarded("Los resultados se guardaron, pero no se pudieron actualizar los tickets.") { writeAffectedTickets(drawId) }
    }

    /** Port of useStore.removeResults (CEO only). */
    suspend fun removeResults(drawId: String) {
        requireAdmin()
        val draw = draws.firstOrNull { it.id == drawId } ?: throw StoreException("Sorteo no encontrado: $drawId")
        if (draw.scheduleDays != null) {
            saveScheduledResults(draw, null)
            return
        }

        val cleared = draw.copy(results = null, resultsEnteredAt = null)
        val payload = mapOf("results" to FieldValue.delete(), "resultsEnteredAt" to FieldValue.delete())
        guarded("No se pudieron eliminar los resultados.") {
            db.collection("draws").document(drawId).set(payload, SetOptions.merge()).await()
        }
        draws = draws.map { if (it.id == drawId) cleared else it }
        recalculatePrizes()
        guarded("Los resultados se eliminaron, pero no se pudieron actualizar los tickets.") { writeAffectedTickets(drawId) }
    }

    private suspend fun writeAffectedTickets(drawId: String) {
        val affected = tickets.filter { drawId in it.drawIds }
        commitUpdates(affected.map { db.collection("tickets").document(it.id) to nonNullValues(it.toFirestore()) })
    }

    private suspend fun saveScheduledResults(draw: Draw, results: List<String>?) {
        val day = panamaDay()
        if (!draw.canRecordResults()) {
            throw StoreException("Los resultados se registran el día del sorteo, después del cierre.")
        }
        val ref = db.collection("draws").document(draw.id)
        val (updated, prizeSettings) = guarded("No se pudieron guardar los resultados del sorteo.") {
            db.runTransaction { tx ->
                val latest = tx.get(ref).data?.let { drawFromMap(draw.id, it) }
                    ?: throw StoreException("Sorteo no encontrado.")
                val time = ServerTime.now()
                if (panamaDay(time) != day || latest.scheduleDays == null || !latest.canRecordResults(time)) {
                    throw StoreException("Cambió el sorteo seleccionado.")
                }
                val next = latest.copy(results = results, resultsEnteredAt = time.takeIf { results != null }, resultDay = day.takeIf { results != null })
                val config = AppSettings().mergeGeneral(tx.get(db.collection("gameSettings").document("general")).data.orEmpty())
                val prices = mapOf("pricePerTime" to config.pricePerTime, "commissionRate" to config.commissionRate,
                    "chancePrices" to config.chancePrices.map { it.toFirestore() })
                val value = results ?: FieldValue.delete()
                tx.update(ref, mapOf("results" to value, "resultDay" to (next.resultDay ?: FieldValue.delete()),
                    "resultsEnteredAt" to (next.resultsEnteredAt ?: FieldValue.delete())))
                tx.update(db.collection("drawPeriods").document(day.toString()), mapOf(
                    "results" to value, "drawSnapshot" to next.toPublicFirestore(), "prizeSettings" to prices,
                ))
                next to config
            }.await()
        }
        guarded("Los resultados se guardaron, pero no se pudieron actualizar los premios.") {
            val window = updated.windowFor(day)
            val stored = db.collection("tickets").whereGreaterThanOrEqualTo("timestamp", window.start)
                .whereLessThan("timestamp", window.end).get(Source.SERVER).await()
            val affected = stored.documents.mapNotNull { doc ->
                val ticket = doc.data?.let { ticketFromMap(doc.id, it) }?.let(window::include) ?: return@mapNotNull null
                val settled = recalculateTicketPrizes(ticket, mapOf(draw.id to updated), prizeSettings)
                doc.reference to nonNullValues(settled.toFirestore()).filterKeys { it in setOf("entries", "drawEntries", "hasResults", "totalPrize", "isWinner") }
            }
            commitUpdates(affected)
        }
    }

    /**
     * Port of useStore.resetSalesData: deletes every ticket, betsControl, archivesDaily (+ `draws` subcollection),
     * archiveRecords and archives document and clears the results of every draw.
     */
    suspend fun resetSalesData() {
        requireAdmin()
        guarded("No se pudieron reiniciar los datos de ventas.") {
            coroutineScope {
                val pending = mutableListOf<Task<Void>>()
                val ticketDocs = db.collection("tickets").get().await().documents
                pending += deleteInBatches(ticketDocs.map { it.reference })

                val clearResults = mapOf<String, Any>("results" to FieldValue.delete(), "resultsEnteredAt" to FieldValue.delete())
                draws.forEach { draw -> pending += db.collection("draws").document(draw.id).update(clearResults) }

                val betControlDocs = db.collection("betsControl").get().await().documents
                pending += deleteInBatches(betControlDocs.map { it.reference })

                val saleCounterDocs = db.collection(SALE_COUNTERS_COLLECTION).get().await().documents
                pending += deleteInBatches(saleCounterDocs.map { it.reference })

                val dailyQuery = async { db.collection("archivesDaily").get().await().documents }
                val recordsQuery = async { db.collection("archiveRecords").get().await().documents }
                val legacyQuery = async { db.collection("archives").get().await().documents }
                val dailyDocs = dailyQuery.await()
                val recordDocs = recordsQuery.await()
                val legacyDocs = legacyQuery.await()
                val legacyDrawDocs = dailyDocs.map { archiveDoc ->
                    async { archiveDoc.reference.collection("draws").get().await().documents }
                }.awaitAll().flatten()
                val archiveRefs = dailyDocs.map { it.reference } + recordDocs.map { it.reference } +
                    legacyDocs.map { it.reference } + legacyDrawDocs.map { it.reference }
                pending += deleteInBatches(archiveRefs)

                pending.forEach { it.await() }
            }
        }
        tickets = emptyList()
        sharedSaleCounters = emptyMap()
        draws = draws.map { it.copy(results = null, resultsEnteredAt = null) }
    }

    private fun deleteInBatches(refs: List<DocumentReference>): List<Task<Void>> =
        refs.chunked(BATCH_SIZE).map { chunk ->
            val batch = db.batch()
            chunk.forEach { batch.delete(it) }
            batch.commit()
        }

    // ---------------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------------

    private suspend fun <T> guarded(
        fallback: String,
        deniedMessage: String = PERMISSION_DENIED_MESSAGE,
        block: suspend () -> T,
    ): T = try {
        block()
    } catch (error: CancellationException) {
        throw error
    } catch (error: StoreException) {
        throw error
    } catch (error: Exception) {
        Log.e(TAG, fallback, error)
        throw StoreException(firestoreErrorMessage(error, fallback, deniedMessage), error)
    }

    private fun firestoreErrorMessage(
        error: Exception,
        fallback: String,
        deniedMessage: String = PERMISSION_DENIED_MESSAGE,
    ): String = when {
        error is FirebaseFirestoreException && error.code == FirebaseFirestoreException.Code.PERMISSION_DENIED -> deniedMessage
        error is FirebaseFirestoreException && error.code == FirebaseFirestoreException.Code.UNAVAILABLE -> NETWORK_ERROR_MESSAGE
        error is FirebaseNetworkException -> NETWORK_ERROR_MESSAGE
        else -> fallback
    }

    private fun nonNullValues(map: Map<String, Any?>): Map<String, Any> = buildMap {
        map.forEach { (key, value) -> if (value != null) put(key, value) }
    }

    private fun firestoreChanges(changes: Map<String, Any?>): Map<String, Any> = buildMap {
        changes.forEach { (key, value) -> firestoreValue(value)?.let { put(key, it) } }
    }

    private fun mergeChanges(base: Map<String, Any?>, changes: Map<String, Any?>): Map<String, Any?> {
        val merged = base.toMutableMap()
        val deleteMarker = FieldValue.delete()
        changes.forEach { (key, value) ->
            when {
                value == null -> Unit
                value == deleteMarker -> merged.remove(key)
                value is FieldValue -> Unit
                else -> merged[key] = firestoreValue(value)
            }
        }
        return merged
    }

    private fun saveCachedUser(user: AppUser?) {
        val editor = prefs.edit()
        if (user == null) {
            editor.remove(KEY_CACHED_USER)
        } else {
            val json = JSONObject().apply {
                put("id", user.id)
                put("name", user.name)
                put("username", user.username)
                user.email?.let { put("email", it) }
                put("role", user.role.wire)
                put("status", user.status)
                put("commission", user.commission)
                user.sellerId?.let { put("sellerId", it) }
                user.saleLimits?.perNumber?.let { put("saleLimitPerNumber", it) }
                user.saleLimits?.total?.let { put("saleLimitTotal", it) }
                user.excessThreshold?.let { put("excessThreshold", it) }
            }
            editor.putString(KEY_CACHED_USER, json.toString())
        }
        editor.apply()
    }

    private fun loadCachedUser(): AppUser? {
        val raw = prefs.getString(KEY_CACHED_USER, null) ?: return null
        return runCatching {
            val json = JSONObject(raw)
            val role = normalizeUserRole(json.optString("role"))
            if (role == null || json.optString("status") != "active") {
                null
            } else {
                AppUser(
                    id = json.getString("id"),
                    name = json.getString("name"),
                    username = json.getString("username"),
                    email = if (json.has("email")) json.getString("email") else null,
                    role = role,
                    status = "active",
                    commission = json.optDouble("commission", 0.2),
                    sellerId = if (json.has("sellerId")) json.getString("sellerId") else null,
                    saleLimits = UserSaleLimits(
                        perNumber = if (json.has("saleLimitPerNumber")) json.getDouble("saleLimitPerNumber") else null,
                        total = if (json.has("saleLimitTotal")) json.getDouble("saleLimitTotal") else null,
                    ).takeUnless { it.isEmpty },
                    excessThreshold = if (json.has("excessThreshold")) json.getDouble("excessThreshold") else null,
                )
            }
        }.getOrNull()
    }

    private object LocalDateCutoff {
        fun startOf(businessDate: String): Long =
            java.time.LocalDate.parse(businessDate).atTime(7, 0).toInstant(java.time.ZoneOffset.UTC).toEpochMilli()
    }

    companion object {
        private const val TAG = "BalotasPa"
        private const val PREFS_NAME = "balotaspa_store"
        private const val KEY_REMEMBERED_USERNAME = "lottopro_remembered_email"
        private const val KEY_CACHED_USER = "lottopro-cached-user"
        private const val KEY_NEXT_SEQUENCE = "lottopro-next-ticket-sequence"
        private const val KEY_LAST_DRAW = "lottopro-last-selected-draw"
        private const val KEY_CURRENT_PAGE = "lottopro-current-page"
        private const val KEY_WELCOME_PREFIX = "lottopro-welcome-v3-"
        private const val WELCOME_DURATION_MS = 5_000L
        private const val CONNECTION_CHECK_THROTTLE_MS = 30_000L
        private const val CONNECTION_ATTEMPTS = 3
        private const val CONNECTION_RETRY_DELAY_MS = 2_000L
        private const val OFFLINE_RETRY_MS = 8_000L
        private const val SOFT_REFRESH_WAIT_MS = 600L
        private const val DAY_MS = 24L * 60 * 60 * 1000
        private const val DAY_CHANGE_MARGIN_MS = 1_000L
        private const val BATCH_SIZE = 450
        private const val SALE_FAILED_MESSAGE = "La venta no pudo ser registrada. Por favor, intente de nuevo."
        private const val PERMISSION_DENIED_MESSAGE = "No tienes permiso para realizar esta acción."
        private const val SALE_DENIED_MESSAGE = "El servidor rechazó la operación: el sorteo ya cerró o tu cuenta no está activa."
        private const val SALE_LIMIT_MESSAGE = "Se alcanzó el límite de ventas de este sorteo."
        private const val SALES_LOADING_MESSAGE = "Cargando las ventas del día. Intenta de nuevo en unos segundos."
        private const val NETWORK_ERROR_MESSAGE = "No se pudo conectar con el servidor. Comprueba tu conexión e intenta de nuevo."
        private val DIGITS = Regex("^\\d+$")
    }
}
