package com.dculus.vesper.core.data.repository

import com.dculus.vesper.core.data.db.BlockDao
import com.dculus.vesper.core.data.db.LockedAppDao
import com.dculus.vesper.core.data.db.toAppEntities
import com.dculus.vesper.core.data.db.toEntity
import com.dculus.vesper.core.data.db.toKey
import com.dculus.vesper.core.data.db.toModel
import com.dculus.vesper.core.model.Block
import com.dculus.vesper.core.model.BlockTarget
import com.dculus.vesper.core.model.LockedApp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.Clock
import javax.inject.Inject

internal class RoomBlockRepository
    @Inject
    constructor(
        private val dao: BlockDao,
        private val categoryApps: CategoryAppsSource,
    ) : BlockRepository {
        override fun observeByTarget(target: BlockTarget): Flow<List<Block>> =
            dao
                .observeByTarget(target.toKey())
                .map { rows -> rows.map { it.toModel() } }
                .withCategoryApps(categoryApps)

        override fun observe(id: String): Flow<Block?> =
            dao
                .observe(id)
                .map { row -> listOfNotNull(row?.toModel()) }
                .withCategoryApps(categoryApps)
                .map { it.firstOrNull() }

        override suspend fun get(id: String): Block? = observe(id).first()

        override suspend fun upsert(block: Block) {
            val covered =
                if (block.categories.isEmpty()) {
                    emptySet()
                } else {
                    block.resolvedWith(categoryApps.observe().first()).categoryApps
                }
            dao.upsert(block.toEntity(), block.toAppEntities(), covered)
        }

        override suspend fun setEnabled(
            id: String,
            enabled: Boolean,
        ) = dao.setEnabled(id, enabled)

        override suspend fun delete(id: String) = dao.delete(id)
    }

internal class RoomLockedAppsRepository
    @Inject
    constructor(
        private val dao: LockedAppDao,
        private val clock: Clock,
    ) : LockedAppsRepository {
        override fun observeAll(): Flow<List<LockedApp>> = dao.observeAll().map { rows -> rows.map { it.toModel() } }

        override fun observeByTarget(target: BlockTarget): Flow<List<LockedApp>> =
            dao.observeByTarget(target.toKey()).map { rows -> rows.map { it.toModel() } }

        override suspend fun lock(
            pkg: String,
            target: BlockTarget,
        ) = dao.insertIfAbsent(LockedApp(pkg, target, clock.instant()).toEntity())

        override suspend fun unlock(
            pkg: String,
            target: BlockTarget,
        ) = dao.delete(pkg, target.toKey())
    }
