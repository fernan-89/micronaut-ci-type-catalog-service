package com.thinklab.infrastructure.adapter.out.persistence.repository;

import com.mongodb.client.model.IndexModel;
import com.mongodb.client.model.IndexOptions;
import com.mongodb.client.model.Indexes;
import com.thinklab.kit.data.DeclaredIndexes;
import jakarta.inject.Singleton;
import org.bson.Document;

import java.util.List;

/**
 * The indexes of the collection, which the kit creates at startup (kit ADR-012). A category has at most one active definition in an
 * organisation (ADR-032). Drafts and inactive ones are left out, because any number of them is expected.
 */
@Singleton
public class TypeDefinitionIndexes implements DeclaredIndexes {

    static final String ACTIVE_CATEGORY = "organisationId_1_category_1_active";

    @Override
    public String collection() {
        return TypeDefinitionMongoRepositoryAdapter.COLLECTION_NAME;
    }

    @Override
    public List<IndexModel> indexes() {
        return List.of(
                new IndexModel(Indexes.ascending("organisationId", "category"),
                        new IndexOptions().name(ACTIVE_CATEGORY).unique(true).partialFilterExpression(new Document("status", "ACTIVE"))));
    }
}
