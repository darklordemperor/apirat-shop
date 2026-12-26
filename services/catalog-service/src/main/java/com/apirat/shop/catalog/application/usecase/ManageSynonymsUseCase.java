package com.apirat.shop.catalog.application.usecase;

import com.apirat.shop.catalog.application.port.SearchTerms;
import com.apirat.shop.catalog.application.port.SynonymRepository;
import com.apirat.shop.catalog.domain.exception.BusinessConflictException;
import com.apirat.shop.catalog.domain.exception.ResourceNotFoundException;
import com.apirat.shop.catalog.domain.model.SynonymGroup;
import com.apirat.shop.support.port.AdminActionLog;
import com.apirat.shop.support.port.AdminActionLog.Admin;
import com.apirat.shop.support.port.AdminActionLog.Target;
import com.apirat.shop.support.port.TransactionRunner;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Admins say which words mean the same, after they saw what customers did not find. */
public class ManageSynonymsUseCase {

    private static final int MAX_MISSED = 50;

    private final SynonymRepository synonyms;
    private final SearchTerms terms;
    private final AdminActionLog actions;
    private final TransactionRunner transactions;
    private final Clock clock;

    public ManageSynonymsUseCase(
            SynonymRepository synonyms,
            SearchTerms terms,
            AdminActionLog actions,
            TransactionRunner transactions,
            Clock clock) {
        this.synonyms = synonyms;
        this.terms = terms;
        this.actions = actions;
        this.transactions = transactions;
        this.clock = clock;
    }

    public List<SynonymGroup> list() {
        return synonyms.findAll();
    }

    /** What most customers looked for in vain in the last 30 days. */
    public List<SearchTerms.Missed> listMissed() {
        return terms.findMissed(MAX_MISSED);
    }

    public SynonymGroup create(List<String> words, Admin admin) {
        return save(new SynonymGroup(UUID.randomUUID(), clean(words)), admin);
    }

    public SynonymGroup change(UUID id, List<String> words, Admin admin) {
        require(id);
        return save(new SynonymGroup(id, clean(words)), admin);
    }

    public void delete(UUID id, Admin admin) {
        transactions.inTransaction(() -> {
            synonyms.lock();
            SynonymGroup group = require(id);
            synonyms.delete(id);
            actions.append(admin, "SYNONYMS_DELETED", target(group), null, Instant.now(clock));
            return null;
        });
    }

    private SynonymGroup save(SynonymGroup group, Admin admin) {
        if (group.words().size() < 2) {
            throw new BusinessConflictException("synonyms-too-few", "A group needs two different words");
        }
        return transactions.inTransaction(() -> {
            synonyms.lock();
            if (synonyms.isTaken(group)) {
                throw new BusinessConflictException("synonym-taken", "Another group has one of the words");
            }
            synonyms.save(group);
            // They may find something now. If not, customers bring them back
            terms.forgetMissed(group.words());
            actions.append(admin, "SYNONYMS_SAVED", target(group), null, Instant.now(clock));
            return group;
        });
    }

    private SynonymGroup require(UUID id) {
        return synonyms.findById(id).orElseThrow(() -> new ResourceNotFoundException("Synonyms not found"));
    }

    private static List<String> clean(List<String> words) {
        return words.stream()
                .map(word -> word.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT))
                .distinct()
                .toList();
    }

    private static Target target(SynonymGroup group) {
        String name = String.join(", ", group.words());
        return new Target(group.id(), name.substring(0, Math.min(name.length(), 255)));
    }
}
