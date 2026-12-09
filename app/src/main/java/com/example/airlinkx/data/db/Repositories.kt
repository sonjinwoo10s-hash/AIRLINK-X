package com.example.airlinkx.data.db

import com.example.airlinkx.core.domain.AirActionType
import com.example.airlinkx.core.domain.DiscoveredPeer
import com.example.airlinkx.core.domain.GestureProfileBundle
import com.example.airlinkx.core.domain.GestureRuleConfig
import com.example.airlinkx.core.domain.GestureType
import com.example.airlinkx.core.domain.ProfileType
import com.example.airlinkx.core.domain.TransferDirection
import com.example.airlinkx.core.domain.TransferItem
import com.example.airlinkx.core.domain.TransferStatus
import com.example.airlinkx.core.domain.TransportChannel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class GestureProfileRepository(private val dao: GestureProfileDao) {

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }

    val profilesFlow: Flow<List<GestureProfileEntity>> = dao.observeProfiles()

    fun observeRules(profileId: Long): Flow<List<GestureRuleConfig>> =
        dao.observeRulesForProfile(profileId).map { list -> list.map { it.toDomain() } }

    suspend fun ensureSeeded() {
        val existing = dao.getAllProfiles()
        if (existing.isEmpty()) {
            DefaultProfileSeeds.allBuiltInProfiles().forEach { bundle ->
                val profileId = dao.insertProfile(
                    GestureProfileEntity(
                        name = bundle.name,
                        type = bundle.type.name,
                        description = bundle.description,
                        isBuiltIn = bundle.isBuiltIn
                    )
                )
                dao.insertRules(bundle.rules.map { it.toEntity(profileId) })
            }
        }
    }

    suspend fun getRulesForProfile(profileId: Long): List<GestureRuleConfig> =
        dao.getRulesForProfile(profileId).map { it.toDomain() }

    suspend fun saveRule(rule: GestureRuleConfig) {
        dao.insertRule(rule.toEntity(rule.profileId))
    }

    suspend fun duplicateProfile(sourceProfileId: Long, newName: String): Long {
        val src = dao.getProfileById(sourceProfileId) ?: return -1L
        val srcRules = dao.getRulesForProfile(sourceProfileId)
        val newId = dao.insertProfile(
            GestureProfileEntity(
                name = newName,
                type = ProfileType.CUSTOM.name,
                description = src.description,
                isBuiltIn = false
            )
        )
        dao.insertRules(srcRules.map { it.copy(id = 0, profileId = newId) })
        return newId
    }

    suspend fun resetBuiltInProfile(profileId: Long) {
        val existing = dao.getProfileById(profileId) ?: return
        val seed = DefaultProfileSeeds.allBuiltInProfiles()
            .firstOrNull { it.type.name == existing.type } ?: return
        dao.deleteRulesForProfile(profileId)
        dao.insertRules(seed.rules.map { it.toEntity(profileId) })
    }

    suspend fun deleteCustomProfile(profileId: Long) {
        dao.deleteCustomProfile(profileId)
    }

    suspend fun exportProfileJson(profileId: Long): String? {
        val profile = dao.getProfileById(profileId) ?: return null
        val rules = dao.getRulesForProfile(profileId).map { it.toDomain() }
        val bundle = GestureProfileBundle(
            id = profile.id,
            name = profile.name,
            type = runCatching { ProfileType.valueOf(profile.type) }.getOrDefault(ProfileType.CUSTOM),
            description = profile.description,
            isBuiltIn = false,
            rules = rules
        )
        return json.encodeToString(bundle)
    }

    suspend fun importProfileJson(rawJson: String): Result<Long> = runCatching {
        val bundle = json.decodeFromString<GestureProfileBundle>(rawJson)
        val id = dao.insertProfile(
            GestureProfileEntity(
                name = "${bundle.name} (Imported)",
                type = ProfileType.CUSTOM.name,
                description = bundle.description,
                isBuiltIn = false
            )
        )
        dao.insertRules(bundle.rules.map { it.copy(id = 0).toEntity(id) })
        id
    }

    private fun GestureRuleEntity.toDomain(): GestureRuleConfig = GestureRuleConfig(
        id = id,
        profileId = profileId,
        gesture = runCatching { GestureType.valueOf(gesture) }.getOrDefault(GestureType.NONE),
        primaryAction = runCatching { AirActionType.valueOf(primaryAction) }.getOrDefault(AirActionType.NONE),
        secondaryAction = runCatching { AirActionType.valueOf(secondaryAction) }.getOrDefault(AirActionType.NONE),
        holdAction = runCatching { AirActionType.valueOf(holdAction) }.getOrDefault(AirActionType.NONE),
        releaseAction = runCatching { AirActionType.valueOf(releaseAction) }.getOrDefault(AirActionType.NONE),
        doubleTriggerEnabled = doubleTriggerEnabled,
        cooldownMs = cooldownMs,
        sensitivity = sensitivity,
        requiresConfirmation = requiresConfirmation,
        enabled = enabled,
        customPackageName = customPackageName,
        customCommand = customCommand
    )

    private fun GestureRuleConfig.toEntity(pid: Long): GestureRuleEntity = GestureRuleEntity(
        id = id,
        profileId = pid,
        gesture = gesture.name,
        primaryAction = primaryAction.name,
        secondaryAction = secondaryAction.name,
        holdAction = holdAction.name,
        releaseAction = releaseAction.name,
        doubleTriggerEnabled = doubleTriggerEnabled,
        cooldownMs = cooldownMs,
        sensitivity = sensitivity,
        requiresConfirmation = requiresConfirmation,
        enabled = enabled,
        customPackageName = customPackageName,
        customCommand = customCommand
    )
}

class TransferRepository(private val dao: TransferRecordDao) {
    val transfersFlow: Flow<List<TransferItem>> = dao.observeTransfers().map { rows ->
        rows.map { r ->
            TransferItem(
                id = r.id,
                fileName = r.fileName,
                mimeType = r.mimeType,
                sizeBytes = r.sizeBytes,
                bytesTransferred = r.bytesTransferred,
                sha256Expected = r.sha256Expected,
                sha256Verified = r.sha256Verified,
                status = runCatching { TransferStatus.valueOf(r.status) }.getOrDefault(TransferStatus.FAILED),
                direction = runCatching { TransferDirection.valueOf(r.direction) }.getOrDefault(TransferDirection.OUTGOING),
                channel = runCatching { TransportChannel.valueOf(r.channel) }.getOrDefault(TransportChannel.LAN_TCP),
                peerName = r.peerName,
                peerAddress = r.peerAddress,
                localUriOrPath = r.localUriOrPath,
                errorMessage = r.errorMessage,
                timestampMs = r.timestampMs
            )
        }
    }

    suspend fun upsert(item: TransferItem) {
        dao.upsert(
            TransferRecordEntity(
                id = item.id,
                fileName = item.fileName,
                mimeType = item.mimeType,
                sizeBytes = item.sizeBytes,
                bytesTransferred = item.bytesTransferred,
                sha256Expected = item.sha256Expected,
                sha256Verified = item.sha256Verified,
                status = item.status.name,
                direction = item.direction.name,
                channel = item.channel.name,
                peerName = item.peerName,
                peerAddress = item.peerAddress,
                localUriOrPath = item.localUriOrPath,
                errorMessage = item.errorMessage,
                timestampMs = item.timestampMs
            )
        )
    }

    suspend fun delete(id: String) = dao.deleteById(id)
    suspend fun clearAll() = dao.clearAll()
}

class PairedDeviceRepository(private val dao: PairedDeviceDao) {
    val devicesFlow: Flow<List<DiscoveredPeer>> = dao.observeDevices().map { rows ->
        rows.map { d ->
            DiscoveredPeer(
                id = d.id,
                displayName = d.displayName,
                hostAddress = d.hostAddress,
                port = d.port,
                channel = runCatching { TransportChannel.valueOf(d.channel) }.getOrDefault(TransportChannel.LAN_TCP),
                isTrusted = d.isTrusted,
                isConnected = false,
                lastSeenMs = d.lastConnectedMs,
                devicePlatform = d.devicePlatform
            )
        }
    }

    suspend fun saveDevice(peer: DiscoveredPeer) {
        dao.upsert(
            PairedDeviceEntity(
                id = peer.id,
                displayName = peer.displayName,
                hostAddress = peer.hostAddress,
                port = peer.port,
                channel = peer.channel.name,
                isTrusted = peer.isTrusted,
                devicePlatform = peer.devicePlatform,
                lastConnectedMs = System.currentTimeMillis()
            )
        )
    }

    suspend fun setTrusted(id: String, trusted: Boolean) = dao.setTrusted(id, trusted)
    suspend fun removeDevice(id: String) = dao.deleteById(id)
    suspend fun clearAll() = dao.clearAll()
}

class SmartRoutineRepository(private val dao: SmartRoutineDao) {
    private val json = Json { ignoreUnknownKeys = true }

    val routinesFlow: Flow<List<com.example.airlinkx.core.domain.SmartRoutineConfig>> =
        dao.observeRoutines().map { rows -> rows.map { it.toDomain() } }

    suspend fun getAll(): List<com.example.airlinkx.core.domain.SmartRoutineConfig> =
        dao.getAllRoutines().map { it.toDomain() }

    suspend fun saveRoutine(config: com.example.airlinkx.core.domain.SmartRoutineConfig): Long =
        dao.insert(config.toEntity())

    suspend fun setEnabled(id: Long, enabled: Boolean) = dao.setEnabled(id, enabled)

    suspend fun updateLastTriggered(id: Long, timestampMs: Long) = dao.updateLastTriggered(id, timestampMs)

    suspend fun deleteRoutine(id: Long) = dao.deleteById(id)

    suspend fun clearAll() = dao.clearAll()

    private fun SmartRoutineEntity.toDomain(): com.example.airlinkx.core.domain.SmartRoutineConfig {
        val actions = runCatching {
            json.decodeFromString<List<String>>(actionSequenceJson)
                .mapNotNull { name -> runCatching { AirActionType.valueOf(name) }.getOrNull() }
        }.getOrDefault(emptyList())
        return com.example.airlinkx.core.domain.SmartRoutineConfig(
            id = id,
            name = name,
            triggerType = runCatching {
                com.example.airlinkx.core.domain.SmartRoutineTriggerType.valueOf(triggerType)
            }.getOrDefault(com.example.airlinkx.core.domain.SmartRoutineTriggerType.MANUAL),
            triggerValue = triggerValue,
            conditionType = runCatching {
                com.example.airlinkx.core.domain.SmartRoutineConditionType.valueOf(conditionType)
            }.getOrDefault(com.example.airlinkx.core.domain.SmartRoutineConditionType.NONE),
            actionSequence = actions,
            actionParameter = actionParameter,
            requiresConfirmation = requiresConfirmation,
            enabled = enabled,
            lastTriggeredMs = lastTriggeredMs
        )
    }

    private fun com.example.airlinkx.core.domain.SmartRoutineConfig.toEntity(): SmartRoutineEntity = SmartRoutineEntity(
        id = id,
        name = name,
        triggerType = triggerType.name,
        triggerValue = triggerValue,
        conditionType = conditionType.name,
        actionSequenceJson = json.encodeToString(actionSequence.map { it.name }),
        actionParameter = actionParameter,
        requiresConfirmation = requiresConfirmation,
        enabled = enabled,
        lastTriggeredMs = lastTriggeredMs
    )
}

