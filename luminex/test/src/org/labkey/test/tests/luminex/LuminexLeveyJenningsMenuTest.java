/*
 * Copyright (c) 2026 LabKey Corporation
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.labkey.test.tests.luminex;

import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.experimental.categories.Category;
import org.labkey.api.query.QueryKey;
import org.labkey.remoteapi.CommandException;
import org.labkey.remoteapi.Connection;
import org.labkey.remoteapi.query.Filter;
import org.labkey.remoteapi.query.SelectRowsCommand;
import org.labkey.remoteapi.query.SelectRowsResponse;
import org.labkey.remoteapi.query.UpdateRowsCommand;
import org.labkey.test.Locator;
import org.labkey.test.TestFileUtils;
import org.labkey.test.TestTimeoutException;
import org.labkey.test.categories.Assays;
import org.labkey.test.categories.Daily;
import org.labkey.test.pages.luminex.LeveyJenningsMenuPage;
import org.labkey.test.util.LogMethod;
import org.labkey.test.util.TestUser;

import java.io.File;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

@Category({Daily.class, Assays.class})
public final class LuminexLeveyJenningsMenuTest extends LuminexTest
{
    private static final String ISOTYPE_A = isotype;
    private static final String ISOTYPE_B = "IgA";
    private static final String CONJUGATE_A = conjugate;
    private static final String CONJUGATE_B = "Biotin";

    private static final String STANDARD1 = "Standard1";
    private static final String STANDARD2 = "Standard2";
    private static final String SINGLE_POINT_CONTROL = "IH5672";

    private static final List<String> ALL_ANTIGENS = List.of("Blank", "ENV1", "ENV2", "ENV3", "ENV4", "ENV5", "ENV6", "ENV7", "GS Analyte A", "GS Analyte B");

    private static final Locator ISOTYPE_COMBO = Locator.id("isotype-combo-box");
    private static final Locator CONJUGATE_COMBO = Locator.id("conjugate-combo-box");

    private static final TestUser SUBFOLDER_EDITOR = new TestUser("analyte_subfolder_editor@luminexljmenu.test");

    @Override
    protected void doCleanup(boolean afterTest) throws TestTimeoutException
    {
        _userHelper.deleteUsers(false, SUBFOLDER_EDITOR.getEmail());
        super.doCleanup(afterTest);
    }

    @BeforeClass
    public static void importRuns()
    {
        ((LuminexLeveyJenningsMenuTest) getCurrentTest()).doImportRuns();
    }

    private void doImportRuns()
    {
        // Standard1 and single point control IH5672 with Blank and ENV1-ENV5
        importRun(1, TestFileUtils.getSampleData("luminex/01-11A12-IgA-Biotin.xls"), ISOTYPE_A, CONJUGATE_A, true);
        // same titration and antigens as run 1 with a second isotype
        importRun(2, TestFileUtils.getSampleData("luminex/02-14A22-IgA-Biotin.xls"), ISOTYPE_B, CONJUGATE_A, true);
        // Standard2 (plus Sample 1, which is neither a standard nor a QC control) with Blank and ENV4-ENV7
        importRun(3, TEST_ASSAY_MULTIPLE_STANDARDS_1, ISOTYPE_A, CONJUGATE_B, false);
        // Standard1 (plus Standard1-CrossplateTitration, which is neither) with GS Analyte A and B
        importRun(4, TEST_ASSAY_LUM_FILE5, ISOTYPE_A, CONJUGATE_A, false);

        // Project Reader lets cross-folder control updates find the row, so they reach the owning folder's permission check
        SUBFOLDER_EDITOR.create(this)
                .addPermission("Editor", getProjectName() + "/" + TEST_ASSAY_SUBFOLDER)
                .addPermission("Reader", getProjectName());
    }

    @Test
    public void testAntigenList()
    {
        LeveyJenningsMenuPage menuPage = goToMenuPage();

        assertEquals("Wrong antigens", ALL_ANTIGENS, menuPage.getAntigens());
        assertEquals("Wrong titrations", List.of(STANDARD1, STANDARD2), menuPage.getTitrations());
        assertEquals("Wrong single point controls", List.of(SINGLE_POINT_CONTROL), menuPage.getSinglePointControls());
        assertFalse("Report links should not include an antigen", menuPage.getTitrationHref(STANDARD1).contains("analyte="));
    }

    @Test
    public void testAntigenFilter()
    {
        LeveyJenningsMenuPage menuPage = goToMenuPage().selectAntigen("ENV1");
        assertEquals("Wrong selection", "Selected: ENV1", menuPage.getAntigensText());
        assertEquals("Wrong titrations for ENV1", List.of(STANDARD1), menuPage.getTitrations());
        assertEquals("Wrong single point controls for ENV1", List.of(SINGLE_POINT_CONTROL), menuPage.getSinglePointControls());
        assertTrue("Report link should include the antigen", menuPage.getTitrationHref(STANDARD1).contains("analyte=ENV1"));

        menuPage = menuPage.clearAntigen();
        assertEquals("Clearing the selection should restore the antigen list", ALL_ANTIGENS, menuPage.getAntigens());

        menuPage = menuPage.selectAntigen("ENV6");
        assertEquals("Wrong titrations for ENV6", List.of(STANDARD2), menuPage.getTitrations());
        assertEquals("Wrong single point controls for ENV6", "No single point controls", menuPage.getSinglePointControlsText());

        menuPage = menuPage.clearAntigen().selectAntigen("GS Analyte A");
        assertEquals("Wrong titrations for GS Analyte A", List.of(STANDARD1), menuPage.getTitrations());
        assertEquals("Wrong single point controls for GS Analyte A", "No single point controls", menuPage.getSinglePointControlsText());

        menuPage = LeveyJenningsMenuPage.beginAt(this, getProjectName(), getUrlParam("rowId"), "NotAnAntigen");
        assertEquals("Wrong selection", "Selected: NotAnAntigen", menuPage.getAntigensText());
        assertEquals("Wrong titrations for unknown antigen", "No titrations", menuPage.getTitrationsText());
        assertEquals("Wrong single point controls for unknown antigen", "No single point controls", menuPage.getSinglePointControlsText());
    }

    @Test
    public void testReportPreSelectsSingleOptions()
    {
        // ENV6 with Standard2 is only in run 3, so the isotype and conjugate are pre-selected
        goToMenuPage().selectAntigen("ENV6").clickTitration(STANDARD2);
        waitForAnalyteSelected("ENV6");
        waitForFormElementToEqual(ISOTYPE_COMBO, ISOTYPE_A);
        waitForFormElementToEqual(CONJUGATE_COMBO, CONJUGATE_B);
        assertElementPresent(Locator.extButtonEnabled("Apply"));

        // ENV1 with Standard1 has two isotypes (runs 1 and 2), so nothing is pre-selected until the user picks one
        goToMenuPage().selectAntigen("ENV1").clickTitration(STANDARD1);
        waitForAnalyteSelected("ENV1");
        assertEquals("Isotype should not be pre-selected", "", getFormElement(ISOTYPE_COMBO));
        assertEquals("Conjugate should not be pre-selected", "", getFormElement(CONJUGATE_COMBO));
        assertElementNotPresent(Locator.extButtonEnabled("Apply"));

        _extHelper.selectComboBoxItem("Isotype:", ISOTYPE_B);
        waitForFormElementToEqual(CONJUGATE_COMBO, CONJUGATE_A);
        assertElementPresent(Locator.extButtonEnabled("Apply"));
    }

    // GH Issue 1686: an editor in one folder can't update analytes owned by another folder, and an update can't rebind DataId
    @Test
    public void testAnalyteUpdatePermissions() throws Exception
    {
        final String schemaName = "assay.Luminex." + QueryKey.encodePart(TEST_ASSAY_LUM);
        final String subfolderPath = getProjectName() + "/" + TEST_ASSAY_SUBFOLDER;
        Connection connection = createDefaultConnection();

        Map<String, Object> target = getAnalyteByName(connection, schemaName, "ENV1");
        Map<String, Object> other = getAnalyteByName(connection, schemaName, "ENV6");
        Object targetRowId = target.get("RowId");
        Object targetDataId = target.get("Data");
        Object originalThreshold = target.get("PositivityThreshold");
        assertNotEquals("Test analytes should come from different runs", targetDataId, other.get("Data"));

        log("Update a project analyte as an editor of the subfolder only");
        SUBFOLDER_EDITOR.doWhileImpersonating(cn -> {
            UpdateRowsCommand crossUpdate = new UpdateRowsCommand(schemaName, "Analyte");
            crossUpdate.addRow(Map.of("RowId", targetRowId, "PositivityThreshold", 999));
            try
            {
                crossUpdate.execute(cn, subfolderPath);
                fail("Subfolder editor should not be able to update an analyte from the project");
            }
            catch (CommandException e)
            {
                log("Cross-folder analyte update rejected with status " + e.getStatusCode());
            }
        });
        assertEquals("Cross-folder update should not change the analyte", originalThreshold, getAnalyteByRowId(connection, schemaName, targetRowId).get("PositivityThreshold"));

        log("Attempt to rebind the analyte's DataId in its own folder");
        UpdateRowsCommand rebindUpdate = new UpdateRowsCommand(schemaName, "Analyte");
        rebindUpdate.addRow(Map.of("RowId", targetRowId, "PositivityThreshold", 999, "DataId", other.get("Data")));
        try
        {
            rebindUpdate.execute(connection, getProjectName());
            fail("Analyte update should not be able to change its DataId");
        }
        catch (CommandException e)
        {
            log("DataId rebind rejected with status " + e.getStatusCode());
        }
        Map<String, Object> afterRebind = getAnalyteByRowId(connection, schemaName, targetRowId);
        assertEquals("Rejected update should not change the analyte's DataId", targetDataId, afterRebind.get("Data"));
        assertEquals("Rejected update should not change the analyte's threshold", originalThreshold, afterRebind.get("PositivityThreshold"));

        log("Update the analyte in its own folder");
        UpdateRowsCommand ownUpdate = new UpdateRowsCommand(schemaName, "Analyte");
        ownUpdate.addRow(Map.of("RowId", targetRowId, "PositivityThreshold", 999));
        ownUpdate.execute(connection, getProjectName());
        assertEquals("Analyte update in its own folder should apply", 999, ((Number) getAnalyteByRowId(connection, schemaName, targetRowId).get("PositivityThreshold")).intValue());

        Map<String, Object> restore = new HashMap<>();
        restore.put("RowId", targetRowId);
        restore.put("PositivityThreshold", originalThreshold);
        UpdateRowsCommand restoreUpdate = new UpdateRowsCommand(schemaName, "Analyte");
        restoreUpdate.addRow(restore);
        restoreUpdate.execute(connection, getProjectName());
    }

    // GH Issue 1724: only an editor of the owning folder can update titration or single point control QC rows, from any folder
    @Test
    public void testControlUpdatePermissions() throws Exception
    {
        verifyControlUpdatePermissions("AnalyteTitration", "Titration", STANDARD1);
        verifyControlUpdatePermissions("AnalyteSinglePointControl", "SinglePointControl", SINGLE_POINT_CONTROL);
    }

    private void verifyControlUpdatePermissions(String queryName, String controlColumn, String controlName) throws Exception
    {
        final String schemaName = "assay.Luminex." + QueryKey.encodePart(TEST_ASSAY_LUM);
        final String subfolderPath = getProjectName() + "/" + TEST_ASSAY_SUBFOLDER;
        Connection connection = createDefaultConnection();

        Map<String, Object> target = selectControlRow(connection, schemaName, queryName, controlColumn, "ENV1", controlName);
        Object analyteId = target.get("Analyte");
        Object controlId = target.get(controlColumn);
        Object otherAnalyteId = selectControlRow(connection, schemaName, queryName, controlColumn, "ENV2", controlName).get("Analyte");
        boolean originalInclude = (Boolean) target.get("IncludeInGuideSetCalculation");
        Map<String, Object> toggleRow = Map.of("Analyte", analyteId, controlColumn, controlId, "IncludeInGuideSetCalculation", !originalInclude);

        log("Update a project " + queryName + " row as an editor of the subfolder only");
        SUBFOLDER_EDITOR.doWhileImpersonating(cn -> {
            UpdateRowsCommand crossUpdate = new UpdateRowsCommand(schemaName, queryName);
            crossUpdate.addRow(toggleRow);
            try
            {
                crossUpdate.execute(cn, subfolderPath);
                fail("Subfolder editor should not be able to update a " + queryName + " row from the project");
            }
            catch (CommandException e)
            {
                assertEquals("Cross-folder " + queryName + " update should fail the owning folder's permission check", 403, e.getStatusCode());
            }
        });
        assertEquals("Cross-folder update should not change the " + queryName + " row", originalInclude,
                selectControlRow(connection, schemaName, queryName, controlColumn, analyteId, controlId).get("IncludeInGuideSetCalculation"));

        log("Attempt to rebind the " + queryName + " row's analyte in its own folder");
        UpdateRowsCommand rebindUpdate = new UpdateRowsCommand(schemaName, queryName);
        rebindUpdate.addRow(Map.of("Analyte", analyteId, controlColumn, controlId, "AnalyteId", otherAnalyteId));
        try
        {
            rebindUpdate.execute(connection, getProjectName());
            fail(queryName + " update should not be able to change its analyte");
        }
        catch (CommandException e)
        {
            assertEquals(queryName + " analyte rebind should fail validation", 400, e.getStatusCode());
        }
        selectControlRow(connection, schemaName, queryName, controlColumn, analyteId, controlId);

        // Levey-Jennings guide set saves send rows from every folder without a container filter
        log("Update the project " + queryName + " row from the subfolder as an editor of both");
        UpdateRowsCommand permittedUpdate = new UpdateRowsCommand(schemaName, queryName);
        permittedUpdate.addRow(toggleRow);
        permittedUpdate.execute(connection, subfolderPath);
        assertEquals(queryName + " update by an editor of the row's folder should apply", !originalInclude,
                selectControlRow(connection, schemaName, queryName, controlColumn, analyteId, controlId).get("IncludeInGuideSetCalculation"));

        UpdateRowsCommand restoreUpdate = new UpdateRowsCommand(schemaName, queryName);
        restoreUpdate.addRow(Map.of("Analyte", analyteId, controlColumn, controlId, "IncludeInGuideSetCalculation", originalInclude));
        restoreUpdate.execute(connection, getProjectName());
    }

    private Map<String, Object> selectControlRow(Connection connection, String schemaName, String queryName, String controlColumn, String analyteName, String controlName) throws Exception
    {
        return selectControlRow(connection, schemaName, queryName, controlColumn, new Filter("Analyte/Name", analyteName), new Filter(controlColumn + "/Name", controlName));
    }

    private Map<String, Object> selectControlRow(Connection connection, String schemaName, String queryName, String controlColumn, Object analyteId, Object controlId) throws Exception
    {
        return selectControlRow(connection, schemaName, queryName, controlColumn, new Filter("Analyte", analyteId), new Filter(controlColumn, controlId));
    }

    private Map<String, Object> selectControlRow(Connection connection, String schemaName, String queryName, String controlColumn, Filter analyteFilter, Filter controlFilter) throws Exception
    {
        SelectRowsCommand select = new SelectRowsCommand(schemaName, queryName);
        select.setColumns(List.of("Analyte", controlColumn, "IncludeInGuideSetCalculation"));
        select.addFilter(analyteFilter);
        select.addFilter(controlFilter);
        SelectRowsResponse response = select.execute(connection, getProjectName());
        assertFalse("No " + queryName + " row found for " + analyteFilter.getValue() + "/" + controlFilter.getValue(), response.getRows().isEmpty());
        return response.getRows().getFirst();
    }

    private Map<String, Object> getAnalyteByName(Connection connection, String schemaName, String analyteName) throws Exception
    {
        return selectAnalyte(connection, schemaName, new Filter("Name", analyteName));
    }

    private Map<String, Object> getAnalyteByRowId(Connection connection, String schemaName, Object rowId) throws Exception
    {
        return selectAnalyte(connection, schemaName, new Filter("RowId", rowId));
    }

    private Map<String, Object> selectAnalyte(Connection connection, String schemaName, Filter filter) throws Exception
    {
        SelectRowsCommand select = new SelectRowsCommand(schemaName, "Analyte");
        select.setColumns(List.of("RowId", "Data", "PositivityThreshold"));
        select.addFilter(filter);
        SelectRowsResponse response = select.execute(connection, getProjectName());
        assertFalse("No analyte found for " + filter.getColumnName(), response.getRows().isEmpty());
        return response.getRows().getFirst();
    }

    private LeveyJenningsMenuPage goToMenuPage()
    {
        goToQCAnalysisPage(TEST_ASSAY_LUM, "view levey-jennings reports");
        return new LeveyJenningsMenuPage(getDriver());
    }

    private void waitForAnalyteSelected(String analyte)
    {
        waitForElement(Locator.tagWithId("div", "analyte-grid-panel")
                .descendant(Locator.byClass("x-grid3-row-selected").withDescendant(Locator.tagWithText("span", analyte))));
    }

    @LogMethod
    private void importRun(int runNumber, File file, String isotype, String conjugate, boolean includeSinglePointControl)
    {
        goToTestAssayHome();
        clickButton("Import Data");
        setFormElement(Locator.name("Network"), "NETWORK" + runNumber);
        clickButton("Next");

        Calendar testDate = Calendar.getInstance();
        testDate.add(Calendar.DATE, runNumber - 10);
        importLuminexRunPageTwo("LJ Menu Run " + runNumber, isotype, conjugate, "", "", "Notebook" + runNumber,
                "Experimental", "TECH", df.format(testDate.getTime()), file, 0);

        if (includeSinglePointControl)
            checkCheckbox(Locator.name("_singlePointControl_" + SINGLE_POINT_CONTROL));

        clickButton("Save and Finish");
    }
}
