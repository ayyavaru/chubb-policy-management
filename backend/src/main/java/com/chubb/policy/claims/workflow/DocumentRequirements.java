package com.chubb.policy.claims.workflow;

import java.util.Collection;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * Mandatory documents per line of business. Document verification cannot be completed while any of
 * these is missing — the verifier must return the claim to REGISTRATION instead.
 *
 * <p>Keyed by line-of-business name so this class stays independent of the policy module.
 */
public final class DocumentRequirements {

    private static final Set<DocumentType> COMMON = EnumSet.of(DocumentType.CLAIM_FORM, DocumentType.BANK_DETAILS);

    private static final Map<String, Set<DocumentType>> BY_LINE = Map.of(
            "PROPERTY", EnumSet.of(DocumentType.PHOTOGRAPHS, DocumentType.REPAIR_ESTIMATE),
            "CASUALTY", EnumSet.of(DocumentType.INCIDENT_REPORT),
            "ABH", EnumSet.of(DocumentType.MEDICAL_REPORT, DocumentType.MEDICAL_INVOICE),
            "MARINE", EnumSet.of(DocumentType.BILL_OF_LADING, DocumentType.SURVEY_REPORT, DocumentType.COMMERCIAL_INVOICE));

    private DocumentRequirements() {}

    public static Set<DocumentType> mandatoryFor(String lineOfBusiness) {
        Set<DocumentType> required = EnumSet.copyOf(COMMON);
        required.addAll(BY_LINE.getOrDefault(lineOfBusiness, Set.of()));
        return required;
    }

    public static Set<DocumentType> missing(String lineOfBusiness, Collection<DocumentType> provided) {
        Set<DocumentType> missing = mandatoryFor(lineOfBusiness);
        missing.removeAll(provided);
        return missing;
    }
}
