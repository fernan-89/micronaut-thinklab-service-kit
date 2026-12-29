package com.thinklab.infrastructure.adapter.out.persistence;

import com.mongodb.client.model.IndexModel;
import com.mongodb.client.model.IndexOptions;
import com.mongodb.client.model.Indexes;
import com.thinklab.kit.data.DeclaredIndexes;
import jakarta.inject.Singleton;

import java.util.List;

/** The indexes, which the kit creates at startup (kit ADR-012). The unique one is what refuses a repeated name when two requests arrive together. */
@Singleton
public class LabSampleIndexes implements DeclaredIndexes {

    @Override
    public String collection() {
        return LabSampleMongoRepositoryAdapter.COLLECTION;
    }

    @Override
    public List<IndexModel> indexes() {
        return List.of(
                new IndexModel(Indexes.ascending("organisationId", "name"), new IndexOptions().name("organisationId_1_name_1").unique(true)),
                new IndexModel(Indexes.ascending("organisationId", "createdAt"), new IndexOptions().name("organisationId_1_createdAt_1")));
    }
}
