package com.linyi.pighealth.farm;

import com.linyi.pighealth.farm.service.ReportFiles;

import java.util.UUID;

/** Overwrites only the object created by the current isolated export test. */
public final class ExportFixture {
    private ExportFixture() {}

    public static void replace(ReportFiles files, UUID object, byte[] bytes) {
        files.put(object, bytes);
    }
}
