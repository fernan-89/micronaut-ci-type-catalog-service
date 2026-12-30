package com.thinklab.infrastructure.adapter.out.persistence.repository;

import com.mongodb.client.model.CountOptions;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Updates;
import com.mongodb.reactivestreams.client.MongoCollection;
import com.thinklab.domain.exception.DuplicateTypeDefinitionException;
import com.thinklab.domain.exception.InvalidTypeDefinitionStatusException;
import com.thinklab.domain.exception.TypeDefinitionNotFoundException;
import com.thinklab.domain.model.TypeDefinition;
import com.thinklab.domain.model.TypeDefinition.CiCategory;
import com.thinklab.domain.model.TypeDefinition.TypeDefinitionAuditEntry;
import com.thinklab.domain.model.TypeDefinition.TypeDefinitionStatus;
import com.thinklab.domain.repository.TypeDefinitionRepository;
import com.thinklab.infrastructure.adapter.out.persistence.entity.TypeDefinitionDocument;
import com.thinklab.infrastructure.adapter.out.persistence.entity.TypeDefinitionDocument.AuditEntryDocument;
import com.thinklab.infrastructure.adapter.out.persistence.entity.TypeDefinitionDocument.TypeDefinitionPersistenceMapper;
import com.thinklab.kit.data.MongoFailures;
import com.thinklab.kit.data.ServiceDatabase;
import jakarta.inject.Singleton;
import org.bson.conversions.Bson;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * MongoDB Reactive Repository Adapter.
 * Implements the pure Domain Port using the low-level Reactive Streams MongoDB Driver and strictly
 * enforces Partial State Mutations: every transition is a single atomic {@code $set} + {@code $push}
 * that also appends the forensic audit entry, so state and ledger can never diverge.
 */
@Singleton
public class TypeDefinitionMongoRepositoryAdapter implements TypeDefinitionRepository {

    private static final Logger log = LoggerFactory.getLogger(TypeDefinitionMongoRepositoryAdapter.class);
    static final String COLLECTION_NAME = "type_definitions";
    private static final String FIELD_ID = "_id";
    private static final String FIELD_UPDATED_AT = "updatedAt";
    private static final String FIELD_AUDIT_TRAIL = "auditTrail";
    private static final String FIELD_ORGANISATION_ID = "organisationId";
    private static final String FIELD_CATEGORY = "category";
    private static final String FIELD_STATUS = "status";

    private final ServiceDatabase database;

    public TypeDefinitionMongoRepositoryAdapter(ServiceDatabase database) {
        this.database = database;
    }

    private MongoCollection<TypeDefinitionDocument> getCollection() {
        return database.collection(COLLECTION_NAME, TypeDefinitionDocument.class);
    }

    @Override
    public Mono<TypeDefinition> create(TypeDefinition typeDefinition) {
        log.debug("[PERSISTENCE] Monolithic create for TypeDefinition Aggregate: {}", typeDefinition.getId());

        TypeDefinitionDocument document = TypeDefinitionPersistenceMapper.toDocument(typeDefinition);

        return Mono.from(getCollection().insertOne(document))
                .map(result -> typeDefinition);
    }

    @Override
    public Mono<TypeDefinition> findById(UUID id, UUID organisationId) {
        return Mono.from(getCollection().find(Filters.and(Filters.eq(FIELD_ID, id), Filters.eq("organisationId", organisationId))).first())
                .map(TypeDefinitionPersistenceMapper::toDomain);
    }

    @Override
    public Flux<TypeDefinition> findAllByOrganisationId(UUID organisationId, CiCategory category, TypeDefinitionStatus status) {
        List<Bson> filters = new ArrayList<>();
        filters.add(Filters.eq(FIELD_ORGANISATION_ID, organisationId));
        if (category != null) {
            filters.add(Filters.eq(FIELD_CATEGORY, category.name()));
        }
        if (status != null) {
            filters.add(Filters.eq(FIELD_STATUS, status.name()));
        }

        return Flux.from(getCollection().find(Filters.and(filters)))
                .map(TypeDefinitionPersistenceMapper::toDomain);
    }

    @Override
    public Mono<Void> updateSchema(UUID id, String jsonSchema, TypeDefinitionAuditEntry auditEntry) {
        Bson update = Updates.combine(
                Updates.set("jsonSchema", jsonSchema),
                Updates.set(FIELD_UPDATED_AT, Instant.now()),
                Updates.push(FIELD_AUDIT_TRAIL, AuditEntryDocument.fromDomain(auditEntry))
        );

        return executeGuarded(id, auditEntry.fromStatus(), update);
    }

    @Override
    public Mono<Void> updateStatus(UUID id, TypeDefinitionStatus status, TypeDefinitionAuditEntry auditEntry) {
        Bson update = Updates.combine(
                Updates.set(FIELD_STATUS, status.name()),
                Updates.set(FIELD_UPDATED_AT, Instant.now()),
                Updates.push(FIELD_AUDIT_TRAIL, AuditEntryDocument.fromDomain(auditEntry))
        );

        return executeGuarded(id, auditEntry.fromStatus(), update)
                .onErrorMap(e -> MongoFailures.isDuplicateKey(e, TypeDefinitionIndexes.ACTIVE_CATEGORY), e -> new DuplicateTypeDefinitionException(
                        "An ACTIVE TypeDefinition already exists for this organisation and category."));
    }

    @Override
    public Mono<Boolean> existsActiveByOrganisationIdAndCategory(UUID organisationId, CiCategory category) {
        Bson filter = Filters.and(
                Filters.eq(FIELD_ORGANISATION_ID, organisationId),
                Filters.eq(FIELD_CATEGORY, category.name()),
                Filters.eq(FIELD_STATUS, TypeDefinitionStatus.ACTIVE.name())
        );

        return Mono.from(getCollection().countDocuments(filter, new CountOptions().limit(1)))
                .map(count -> count > 0)
                .defaultIfEmpty(false);
    }

    @Override
    public Mono<TypeDefinition> findActiveByOrganisationIdAndCategory(UUID organisationId, CiCategory category) {
        Bson filter = Filters.and(
                Filters.eq(FIELD_ORGANISATION_ID, organisationId),
                Filters.eq(FIELD_CATEGORY, category.name()),
                Filters.eq(FIELD_STATUS, TypeDefinitionStatus.ACTIVE.name())
        );

        return Mono.from(getCollection().find(filter).first())
                .map(TypeDefinitionPersistenceMapper::toDomain);
    }

    /** A guarded write (platform race audit): only if the type definition still has the status the caller read, the {@code fromStatus} of the audit entry. */
    private Mono<Void> executeGuarded(UUID id, Object fromStatus, Bson update) {
        Bson filter = Filters.and(Filters.eq(FIELD_ID, id), Filters.eq(FIELD_STATUS, fromStatus.toString()));
        return Mono.from(getCollection().updateOne(filter, update))
                .flatMap(result -> {
                    if (result.getMatchedCount() > 0) {
                        return Mono.<Void>empty();
                    }
                    return Mono.from(getCollection().countDocuments(Filters.eq(FIELD_ID, id)))
                            .flatMap(count -> count == 0
                                    ? Mono.<Void>error(new TypeDefinitionNotFoundException(id))
                                    : Mono.<Void>error(new InvalidTypeDefinitionStatusException(
                                            "The type definition was changed by someone else while this change was being recorded; read it again and retry.")));
                });
    }
}
