package com.thinklab.infrastructure.adapter.out.persistence.repository;

import com.mongodb.client.model.IndexModel;
import com.thinklab.kit.data.DeclaredIndexes;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Which indexes the service asks the kit for. That MongoDB creates and obeys them is proved in the integration suite. */
class DeclaredIndexesTest {

    private static List<String> names(DeclaredIndexes declared, Predicate<IndexModel> which) {
        return declared.indexes().stream().filter(which).map(index -> index.getOptions().getName()).toList();
    }

    @Test
    @DisplayName("type definition: every index keeps the name it has in the databases that already exist")
    void typeDefinitionIndexes() {
        TypeDefinitionIndexes declared = new TypeDefinitionIndexes();

        assertEquals(TypeDefinitionMongoRepositoryAdapter.COLLECTION_NAME, declared.collection());
        assertEquals(List.of("organisationId_1_category_1_active"), names(declared, index -> true));
        assertEquals(List.of("organisationId_1_category_1_active"), names(declared, index -> index.getOptions().isUnique()));
        assertEquals(List.of("organisationId_1_category_1_active"), names(declared, index -> index.getOptions().getPartialFilterExpression() != null));
    }
}
