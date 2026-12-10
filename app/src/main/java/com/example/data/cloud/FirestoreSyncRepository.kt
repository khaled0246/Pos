package com.example.data.cloud

import android.content.Context
import androidx.annotation.Keep
import com.example.R
import com.example.data.local.BusinessEntity
import com.example.data.local.PlanTier
import com.example.data.local.SubscriptionStatus
import com.example.data.local.SyncOutboxEntity
import com.example.data.local.UserEntity
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import org.json.JSONObject

@Keep
@IgnoreExtraProperties
data class CloudSubscriptionDto(
    val userId: String = "",
    val ownerEmail: String = "",
    val businessName: String = "",
    val planTier: String = PlanTier.TRIAL.name,
    val status: String = SubscriptionStatus.TRIALING.name,
    val maxBranches: Long = 2L,
    val maxEmployees: Long = 5L,
    val monthlyPriceEgp: Double = 0.0,
    val trialEndsAtMillis: Long = 0L,
    val renewsAtMillis: Long = 0L,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudBusinessDto(
    val userId: String = "",
    val businessId: String = "",
    val name: String = "",
    val storeType: String = "GENERAL",
    val phone: String = "",
    val address: String = "",
    val taxNumber: String = "",
    val currencyCode: String = "EGP",
    val taxEnabled: Boolean = true,
    val taxRatePercent: Double = 14.0,
    val receiptFooter: String = "",
    val updatedAtEpoch: Long = 0L,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudSyncDocDto(
    val userId: String = "",
    val businessId: String = "",
    val entityId: String = "",
    val entityType: String = "",
    val branchId: String = "",
    val title: String = "",
    val status: String = "",
    val amount: Double = 0.0,
    val quantity: Double = 0.0,
    val deleted: Boolean = false,
    val payload: Map<String, Any?> = emptyMap(),
    val updatedAtEpoch: Long = 0L,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

class FirestoreSyncRepository(
    private val db: FirebaseFirestore?,
    private val auth: FirebaseAuth? = null
) {
    constructor(context: Context) : this(
        db = if (FirebaseApp.getApps(context).isNotEmpty()) {
            FirebaseFirestore.getInstance(
                context.applicationContext.getString(R.string.firestore_database_id)
            )
        } else {
            null
        },
        auth = if (FirebaseApp.getApps(context).isNotEmpty()) Firebase.auth else null
    )

    fun isSignedIn(): Boolean = auth?.currentUser != null

    private fun requireDb(): FirebaseFirestore =
        db ?: throw IllegalStateException("Firebase is not initialized.")

    private fun requireUserId(): String {
        return auth?.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    suspend fun upsertUserProfile(user: UserEntity, activeBusinessId: String): Result<Unit> {
        val path = "users/${user.id}"
        return try {
            val uid = requireUserId()
            check(uid == user.id) { "Refusing cross-user profile write." }
            val docRef = requireDb().collection("users").document(uid)
            val snap = docRef.get().await()
            if (snap.exists()) {
                val updates = mapOf(
                    "fullName" to user.fullName.take(120).ifBlank { "Owner" },
                    "email" to user.email.take(180).ifBlank { "owner@smartpos.app" },
                    "activeBusinessId" to activeBusinessId.take(128),
                    "languageCode" to if (user.languageCode == "en") "en" else "ar",
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.update(updates).await()
            } else {
                val createPayload = mapOf(
                    "userId" to uid,
                    "fullName" to user.fullName.take(120).ifBlank { "Owner" },
                    "email" to user.email.take(180).ifBlank { "owner@smartpos.app" },
                    "activeBusinessId" to activeBusinessId.take(128),
                    "languageCode" to if (user.languageCode == "en") "en" else "ar",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.set(createPayload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun upsertSubscription(user: UserEntity, businessName: String): Result<Unit> {
        val path = "platform_subscriptions/${user.id}"
        return try {
            val uid = requireUserId()
            val tier = PlanTier.entries.firstOrNull { it.name == user.planTier } ?: PlanTier.TRIAL
            val docRef = requireDb().collection("platform_subscriptions").document(uid)
            val snap = docRef.get().await()
            val validStatus = SubscriptionStatus.entries
                .firstOrNull { it.name == user.subscriptionStatus }
                ?.takeIf { it == SubscriptionStatus.TRIALING || it == SubscriptionStatus.ACTIVE }
                ?: SubscriptionStatus.TRIALING

            if (snap.exists()) {
                val updates = mapOf(
                    "businessName" to businessName.take(120),
                    "planTier" to tier.name,
                    "status" to validStatus.name,
                    "maxBranches" to user.maxBranches.coerceIn(1, 500),
                    "maxEmployees" to user.maxEmployees.coerceIn(1, 2000),
                    "monthlyPriceEgp" to tier.priceEgp,
                    "renewsAtMillis" to user.renewsAt,
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.update(updates).await()
            } else {
                val payload = mapOf(
                    "userId" to uid,
                    "ownerEmail" to user.email.take(180).ifBlank { "owner@smartpos.app" },
                    "businessName" to businessName.take(120),
                    "planTier" to tier.name,
                    "status" to validStatus.name,
                    "maxBranches" to user.maxBranches.coerceIn(1, 500),
                    "maxEmployees" to user.maxEmployees.coerceIn(1, 2000),
                    "monthlyPriceEgp" to tier.priceEgp,
                    "trialEndsAtMillis" to user.trialEndsAt,
                    "renewsAtMillis" to user.renewsAt,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun fetchMySubscription(uid: String): Result<CloudSubscriptionDto?> {
        val path = "platform_subscriptions/$uid"
        return try {
            val currentUid = requireUserId()
            check(currentUid == uid)
            val snap = requireDb().collection("platform_subscriptions").document(uid).get().await()
            val dto = if (snap.exists()) {
                snap.toObject(CloudSubscriptionDto::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            } else null
            Result.success(dto)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    fun observeAllSubscriptionsForAdmin(): Flow<List<CloudSubscriptionDto>> {
        val path = "platform_subscriptions"
        val firestore = db ?: return flowOf(emptyList())
        return firestore.collection(path)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(CloudSubscriptionDto::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                handleFirestoreError(firestoreError ?: error, OperationType.LIST, path)
                throw error
            }
    }

    suspend fun adminUpdateSubscription(
        targetUserId: String,
        tier: PlanTier,
        status: SubscriptionStatus,
        maxBranches: Int,
        maxEmployees: Int
    ): Result<Unit> {
        val path = "platform_subscriptions/$targetUserId"
        return try {
            requireUserId()
            require(targetUserId.isNotBlank())
            val updates = mapOf(
                "planTier" to tier.name,
                "status" to status.name,
                "maxBranches" to maxBranches.coerceIn(1, 500),
                "maxEmployees" to maxEmployees.coerceIn(1, 2000),
                "monthlyPriceEgp" to tier.priceEgp,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            requireDb().collection("platform_subscriptions").document(targetUserId).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun upsertBusiness(business: BusinessEntity): Result<Unit> {
        val path = "users/${business.ownerUserId}/businesses/${business.id}"
        return try {
            val uid = requireUserId()
            check(uid == business.ownerUserId)
            val docRef = requireDb().collection("users").document(uid).collection("businesses").document(business.id)
            val snap = docRef.get().await()
            if (snap.exists()) {
                val updates = mapOf(
                    "name" to business.name.take(120).ifBlank { "My Store" },
                    "storeType" to business.storeType.take(80),
                    "phone" to business.phone.take(40),
                    "address" to business.address.take(240),
                    "taxNumber" to business.taxNumber.take(60),
                    "currencyCode" to business.currencyCode.take(10),
                    "taxEnabled" to business.taxEnabled,
                    "taxRatePercent" to business.taxRatePercent.coerceIn(0.0, 100.0),
                    "receiptFooter" to business.receiptFooter.take(300),
                    "updatedAtEpoch" to business.updatedAt,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(updates).await()
            } else {
                val createMap = mapOf(
                    "userId" to uid,
                    "businessId" to business.id,
                    "name" to business.name.take(120).ifBlank { "My Store" },
                    "storeType" to business.storeType.take(80),
                    "phone" to business.phone.take(40),
                    "address" to business.address.take(240),
                    "taxNumber" to business.taxNumber.take(60),
                    "currencyCode" to business.currencyCode.take(10),
                    "taxEnabled" to business.taxEnabled,
                    "taxRatePercent" to business.taxRatePercent.coerceIn(0.0, 100.0),
                    "receiptFooter" to business.receiptFooter.take(300),
                    "updatedAtEpoch" to business.updatedAt,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(createMap).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun pushOutboxItem(item: SyncOutboxEntity): Result<Unit> {
        val uid = auth?.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Unauthenticated"))
        val path = "users/$uid/${item.collectionName}/${item.entityId}"
        return try {
            val payloadJson = JSONObject(item.payloadJson)
            val payloadMap = mutableMapOf<String, Any>()
            val keys = payloadJson.keys()
            var count = 0
            while (keys.hasNext() && count < 58) {
                val k = keys.next()
                val v = payloadJson.opt(k)
                if (v != null && v != JSONObject.NULL) {
                    payloadMap[k] = when (v) {
                        is Number, is Boolean, is String -> v
                        else -> v.toString()
                    }
                    count++
                }
            }

            val title = (payloadMap["title"]?.toString() ?: payloadMap["name"]?.toString() ?: item.entityType).take(200)
            val branchId = (payloadMap["branchId"]?.toString() ?: "").take(128)
            val status = (payloadMap["status"]?.toString() ?: "").take(60)
            val amount = (payloadMap["amount"] as? Number)?.toDouble()
                ?: (payloadMap["totalAmount"] as? Number)?.toDouble()
                ?: (payloadMap["sellingPrice"] as? Number)?.toDouble()
                ?: 0.0
            val quantity = (payloadMap["quantity"] as? Number)?.toDouble()
                ?: (payloadMap["stockQty"] as? Number)?.toDouble()
                ?: 0.0
            val deleted = (payloadMap["isDeleted"] as? Boolean) ?: false

            val docRef = requireDb().collection("users").document(uid)
                .collection(item.collectionName).document(item.entityId)

            val immutableCollection = item.collectionName in setOf("stock_movements", "audit_logs", "payments")
            val snap = docRef.get().await()
            if (snap.exists()) {
                if (immutableCollection) {
                    return Result.success(Unit)
                }
                val updateMap = mapOf(
                    "businessId" to item.businessId,
                    "branchId" to branchId,
                    "title" to title,
                    "status" to status,
                    "amount" to amount,
                    "quantity" to quantity,
                    "deleted" to deleted,
                    "payload" to payloadMap,
                    "updatedAtEpoch" to item.updatedAtEpoch,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(updateMap).await()
            } else {
                val createMap = mapOf(
                    "userId" to uid,
                    "businessId" to item.businessId,
                    "entityId" to item.entityId,
                    "entityType" to item.entityType,
                    "branchId" to branchId,
                    "title" to title,
                    "status" to status,
                    "amount" to amount,
                    "quantity" to quantity,
                    "deleted" to deleted,
                    "payload" to payloadMap,
                    "updatedAtEpoch" to item.updatedAtEpoch,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(createMap).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun fetchBusinesses(uid: String): Result<List<CloudBusinessDto>> {
        val path = "users/$uid/businesses"
        return try {
            val currentUid = requireUserId()
            check(currentUid == uid)
            val snap = requireDb().collection("users").document(uid).collection("businesses").get().await()
            Result.success(snap.toObjects(CloudBusinessDto::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    suspend fun fetchSyncCollection(uid: String, collectionName: String): Result<List<CloudSyncDocDto>> {
        val path = "users/$uid/$collectionName"
        return try {
            val currentUid = requireUserId()
            check(currentUid == uid)
            val snap = requireDb().collection("users").document(uid).collection(collectionName).get().await()
            Result.success(snap.toObjects(CloudSyncDocDto::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }
}
