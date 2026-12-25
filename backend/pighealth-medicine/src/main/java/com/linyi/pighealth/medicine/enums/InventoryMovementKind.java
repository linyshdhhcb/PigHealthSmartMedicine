package com.linyi.pighealth.medicine.enums;

/** Accepted stock actions; the API continues to accept their exact uppercase names. */
public enum InventoryMovementKind {
    RECEIPT, ISSUE, COUNT, REVERSAL;

    public static boolean supports(String value) {
        if (value == null) return false;
        for (var kind : values()) if (kind.name().equals(value)) return true;
        return false;
    }
}
