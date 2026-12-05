package dev.klosek.sectors.backend.infra.persistence.repository

import dev.klosek.sectors.backend.infra.persistence.document.PlayerStateDocument
import org.springframework.data.mongodb.repository.MongoRepository
import java.util.UUID

interface StateMongoRepository : MongoRepository<PlayerStateDocument, UUID>
