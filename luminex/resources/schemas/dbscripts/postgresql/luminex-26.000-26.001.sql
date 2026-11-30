/*
 * Copyright (c) 2026 LabKey Corporation
 *
 * Licensed under the Apache License, Version 2.0: http://www.apache.org/licenses/LICENSE-2.0
 */
-- The old UQ_WellExclusion never fired: every exclusion type leaves Type or Dilution null, and nulls are distinct.
-- Merge each duplicate's analytes into the lowest RowId so the excluded data doesn't change.
CREATE TEMPORARY TABLE WellExclusionDuplicate AS
    SELECT RowId, KeepRowId FROM (
        SELECT RowId, MIN(RowId) OVER (PARTITION BY DataId, COALESCE(Description, ''), COALESCE(Type, ''), COALESCE(Well, ''), COALESCE(Dilution, -1)) AS KeepRowId
        FROM luminex.WellExclusion
    ) x
    WHERE RowId <> KeepRowId;

INSERT INTO luminex.WellExclusionAnalyte (AnalyteId, WellExclusionId)
    SELECT DISTINCT wea.AnalyteId, d.KeepRowId
    FROM luminex.WellExclusionAnalyte wea
    JOIN WellExclusionDuplicate d ON d.RowId = wea.WellExclusionId
    WHERE NOT EXISTS (SELECT 1 FROM luminex.WellExclusionAnalyte k WHERE k.WellExclusionId = d.KeepRowId AND k.AnalyteId = wea.AnalyteId);

DELETE FROM luminex.WellExclusionAnalyte WHERE WellExclusionId IN (SELECT RowId FROM WellExclusionDuplicate);
DELETE FROM luminex.WellExclusion WHERE RowId IN (SELECT RowId FROM WellExclusionDuplicate);
DROP TABLE WellExclusionDuplicate;

DROP INDEX luminex.UQ_WellExclusion;
-- switch to NULLS NOT DISTINCT once we require PG 15
CREATE UNIQUE INDEX UQ_WellExclusion ON luminex.WellExclusion (DataId, COALESCE(Description, ''), COALESCE(Type, ''), COALESCE(Well, ''), COALESCE(Dilution, -1));
DROP INDEX luminex.IDX_LuminexWellExclusion_DataId;
