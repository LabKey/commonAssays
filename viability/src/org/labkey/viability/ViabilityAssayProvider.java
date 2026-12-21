/*
 * Copyright (c) 2009-2026 LabKey Corporation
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

package org.labkey.viability;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.labkey.api.assay.AbstractAssayProvider;
import org.labkey.api.assay.AssayDataCollector;
import org.labkey.api.assay.AssayDataType;
import org.labkey.api.assay.AssayPipelineProvider;
import org.labkey.api.assay.AssayProtocolSchema;
import org.labkey.api.assay.AssayProvider;
import org.labkey.api.assay.AssayResultsView;
import org.labkey.api.assay.AssayTableMetadata;
import org.labkey.api.assay.AssayUrls;
import org.labkey.api.assay.actions.AssayHeaderView;
import org.labkey.api.assay.actions.AssayRunUploadForm;
import org.labkey.api.assay.transform.DataExchangeHandler;
import org.labkey.api.data.Container;
import org.labkey.api.data.ContainerFilter;
import org.labkey.api.data.TableSelector;
import org.labkey.api.exp.Lsid;
import org.labkey.api.exp.PropertyDescriptor;
import org.labkey.api.exp.PropertyType;
import org.labkey.api.exp.api.ExpData;
import org.labkey.api.exp.api.ExpProtocol;
import org.labkey.api.exp.api.ExperimentService;
import org.labkey.api.exp.property.Domain;
import org.labkey.api.exp.property.DomainProperty;
import org.labkey.api.exp.property.PropertyService;
import org.labkey.api.gwt.client.DefaultValueType;
import org.labkey.api.module.ModuleLoader;
import org.labkey.api.pipeline.PipelineProvider;
import org.labkey.api.query.FieldKey;
import org.labkey.api.query.QueryView;
import org.labkey.api.security.User;
import org.labkey.api.security.permissions.DeletePermission;
import org.labkey.api.security.permissions.InsertPermission;
import org.labkey.api.study.assay.ParticipantVisitResolverType;
import org.labkey.api.util.FileType;
import org.labkey.api.util.PageFlowUtil;
import org.labkey.api.util.Pair;
import org.labkey.api.view.ActionURL;
import org.labkey.api.view.HtmlView;
import org.labkey.api.view.HttpView;
import org.labkey.api.view.NavTree;
import org.labkey.api.view.ViewContext;
import org.springframework.beans.PropertyValue;
import org.springframework.validation.BindException;
import org.springframework.web.servlet.ModelAndView;

import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * User: kevink
 * Date: Sep 15, 2009
 */
public class ViabilityAssayProvider extends AbstractAssayProvider
{
    public static final String NAME = "Viability";
    public static final String SPECIMENIDS_PROPERTY_NAME = "SpecimenIDs";
    public static final String SPECIMENIDS_PROPERTY_CAPTION = "Specimen IDs";

    public static final String SAMPLE_NUM_PROPERTY_NAME = "SampleNum";
    public static final String SAMPLE_NUM_PROPERTY_CAPTION = "Sample Number";
    public static final String POOL_ID_PROPERTY_NAME = "PoolID";
    public static final String POOL_ID_PROPERTY_CAPTION = "Pool ID";
    public static final String TOTAL_CELLS_PROPERTY_NAME = "TotalCells";
    public static final String TOTAL_CELLS_PROPERTY_CAPTION = "Total Cells";
    public static final String VIABLE_CELLS_PROPERTY_NAME = "ViableCells";
    public static final String VIABLE_CELLS_PROPERTY_CAPTION = "Viable Cells";
    public static final String ORIGINAL_CELLS_PROPERTY_NAME = "Original";
    public static final String ORIGINAL_CELLS_PROPERTY_CAPTION = "Original Cells";
    public static final String VIABILITY_PROPERTY_NAME = "Viability";
    public static final String RECOVERY_PROPERTY_NAME = "Recovery";

    private static final String RESULT_DOMAIN_NAME = "Result Fields";
    public static final String RESULT_LSID_PREFIX = "ViabilityResult";

    public ViabilityAssayProvider()
    {
        super("ViabilityAssayProtocol", "ViabilityAssayRun", "Viability" + RESULT_LSID_PREFIX_PART, (AssayDataType) ExperimentService.get().getDataType(GuavaDataHandler.NAMESPACE), ModuleLoader.getInstance().getModule(ViabilityModule.NAME));
    }

    /** Relative from Results table. */
    static class ResultsAssayTableMetadata extends AssayTableMetadata
    {
        public ResultsAssayTableMetadata(AssayProvider provider, ExpProtocol protocol)
        {
            super(provider, protocol, null, FieldKey.fromParts("Run"), FieldKey.fromParts("RowId"), "RowId", FieldKey.fromParts("LSID"));
        }

        @Override
        public FieldKey getSpecimenIDFieldKey()
        {
            // Can't lookup to Specimen ID from Results table
            return null;
        }

        @Override
        public FieldKey getTargetStudyFieldKey()
        {
            // Always use the TargetStudy copied to the viability.results table
            return FieldKey.fromParts(AbstractAssayProvider.TARGET_STUDY_PROPERTY_NAME);
        }

    }

    /** Relative from ResultSpecimens table. */
    static class ResultsSpecimensAssayTableMetadata extends AssayTableMetadata
    {
        public ResultsSpecimensAssayTableMetadata(AssayProvider provider, ExpProtocol protocol)
        {
            super(provider, protocol, FieldKey.fromParts("ResultID"), FieldKey.fromParts("ResultID", "Run"), FieldKey.fromParts("ResultID"), "ResultId", FieldKey.fromParts("LSID"));
        }

        @Override
        public FieldKey getSpecimenIDFieldKey()
        {
            return FieldKey.fromParts(AbstractAssayProvider.SPECIMENID_PROPERTY_NAME);
        }

        @Override
        public FieldKey getTargetStudyFieldKey()
        {
            // Always use the TargetStudy copied to the viability.results table
            return new FieldKey(getResultRowIdFieldKey(), AbstractAssayProvider.TARGET_STUDY_PROPERTY_NAME);
        }
    }

    /*package*/ static class ResultDomainProperty
    {
        public String name, label, description;
        public PropertyType type;

        public boolean required = true;
        public boolean hideInUploadWizard = false;
        public boolean editableInUploadWizard = false;
        public int inputLength = 9;
        public String format;

        public ResultDomainProperty(String name, String label, PropertyType type, String description)
        {
            this.name = name;
            this.label = label;
            this.description = description;
            this.type = type;
        }
    }

    /*package*/ static Map<String, ResultDomainProperty> RESULT_DOMAIN_PROPERTIES;

    static {
        ResultDomainProperty[] props = new ResultDomainProperty[] {
            new ResultDomainProperty(SAMPLE_NUM_PROPERTY_NAME, SAMPLE_NUM_PROPERTY_CAPTION, PropertyType.INTEGER, "Sample number"),

            new ResultDomainProperty(PARTICIPANTID_PROPERTY_NAME, PARTICIPANTID_PROPERTY_CAPTION, PropertyType.STRING, "Used with either " + VISITID_PROPERTY_NAME + " or " + DATE_PROPERTY_NAME + " to identify subject and timepoint for assay."),
            new ResultDomainProperty(VISITID_PROPERTY_NAME,  VISITID_PROPERTY_CAPTION, PropertyType.DOUBLE, "Used with " + PARTICIPANTID_PROPERTY_NAME + " to identify subject and timepoint for assay."),
            new ResultDomainProperty(DATE_PROPERTY_NAME,  DATE_PROPERTY_CAPTION, PropertyType.DATE_TIME, "Used with " + PARTICIPANTID_PROPERTY_NAME + " to identify subject and timepoint for assay."),
            new ResultDomainProperty(SPECIMENIDS_PROPERTY_NAME,  SPECIMENIDS_PROPERTY_CAPTION, PropertyType.STRING, "When a matching specimen exists in a study, can be used to identify subject and timepoint for assay."),

            new ResultDomainProperty(POOL_ID_PROPERTY_NAME, POOL_ID_PROPERTY_CAPTION, PropertyType.STRING, "Unique identifier for each pool of specimens"),
            // CONSIDER: Cell count properties should be integer values instead of doubles.
            new ResultDomainProperty(TOTAL_CELLS_PROPERTY_NAME, TOTAL_CELLS_PROPERTY_CAPTION, PropertyType.DOUBLE, "Total cell count"),
            new ResultDomainProperty(VIABLE_CELLS_PROPERTY_NAME, VIABLE_CELLS_PROPERTY_CAPTION, PropertyType.DOUBLE, "Total viable cell count"),
            new ResultDomainProperty(ORIGINAL_CELLS_PROPERTY_NAME, ORIGINAL_CELLS_PROPERTY_CAPTION, PropertyType.DOUBLE, "Original cell count (sum of specimen vials original cell count)"),

            // Computed properties
            new ResultDomainProperty(VIABILITY_PROPERTY_NAME, VIABILITY_PROPERTY_NAME, PropertyType.DOUBLE, "Percent viable cell count"),
            new ResultDomainProperty(RECOVERY_PROPERTY_NAME, RECOVERY_PROPERTY_NAME, PropertyType.DOUBLE, "Percent recovered cell count (viable cells / (sum of specimen vials original cell count)"),

            // NOTE: TargetStudy is a column on the viability.results table, but we don't create a property descriptor for it by default.
        };

        LinkedHashMap<String, ResultDomainProperty> map = new LinkedHashMap<>();
        for (ResultDomainProperty prop : props)
        {
            map.put(prop.name, prop);
        }

        map.get(POOL_ID_PROPERTY_NAME).hideInUploadWizard = true;
        map.get(RECOVERY_PROPERTY_NAME).hideInUploadWizard = true;
        map.get(ORIGINAL_CELLS_PROPERTY_NAME).hideInUploadWizard = true;

        map.get(PARTICIPANTID_PROPERTY_NAME).editableInUploadWizard = true;
        map.get(VISITID_PROPERTY_NAME).editableInUploadWizard = true;
        map.get(DATE_PROPERTY_NAME).editableInUploadWizard = true;
        map.get(SPECIMENIDS_PROPERTY_NAME).editableInUploadWizard = true;

        map.get(VISITID_PROPERTY_NAME).required = false;
        map.get(DATE_PROPERTY_NAME).required = false;

        map.get(SAMPLE_NUM_PROPERTY_NAME).inputLength = 3;
        map.get(VIABILITY_PROPERTY_NAME).format = "#0.0#%";
        map.get(RECOVERY_PROPERTY_NAME).format = "#0.0#%";
        map.get(TOTAL_CELLS_PROPERTY_NAME).format = "0.000E0";
        map.get(VIABLE_CELLS_PROPERTY_NAME).format = "0.000E0";
        map.get(ORIGINAL_CELLS_PROPERTY_NAME).format = "0.000E0";

        RESULT_DOMAIN_PROPERTIES = Collections.unmodifiableMap(map);
    }

    @Override
    public String getName()
    {
        return NAME;
    }

    @Override
    public String getDescription()
    {
        return "Imports Guava ViaCount and ExpressPlus cell count and viability data.";
    }

    @NotNull
    @Override
    public AssayTableMetadata getTableMetadata(@NotNull ExpProtocol protocol)
    {
        return new ResultsAssayTableMetadata(this, protocol);
    }

    @Override
    public AssayProtocolSchema createProtocolSchema(User user, Container container, @NotNull ExpProtocol protocol, @Nullable Container targetStudy)
    {
        return new ViabilityAssaySchema(user, container, this, protocol, targetStudy);
    }

    @Override
    public HttpView<?> getDataDescriptionView(AssayRunUploadForm form)
    {
        return HtmlView.of("Currently the only supported file type is the Guava comma separated values (.csv) file format.");
    }

    @Override
    public Set<ExpData> getDatasForResultRows(Collection<Long> rowIds, ExpProtocol protocol, ResolverCache cache)
    {
        Set<ExpData> result = new HashSet<>();
        for (Long rowId : rowIds)
        {
            ExpData data = ViabilityManager.getResultExpData(rowId);
            if (data != null)
            {
                result.add(data);
            }
        }
        return result;
    }

    @Override
    protected Map<String, Set<String>> getRequiredDomainProperties()
    {
        Map<String, Set<String>> domainMap = super.getRequiredDomainProperties();
        Set<String> propertyNames = new HashSet<>();
        for (Map.Entry<String, ResultDomainProperty> entry : RESULT_DOMAIN_PROPERTIES.entrySet())
        {
            ResultDomainProperty prop = entry.getValue();
            if (prop.required)
                propertyNames.add(entry.getKey());
        }
        domainMap.put(ExpProtocol.ASSAY_DOMAIN_DATA, propertyNames);
        return domainMap;
    }

    @Override
    public boolean allowDefaultValues(Domain domain)
    {
        return true;
    }

    @Override
    public DefaultValueType[] getDefaultValueOptions(Domain domain)
    {
        Lsid domainLsid = new Lsid(domain.getTypeURI());
        if (ExpProtocol.ASSAY_DOMAIN_DATA.equals(domainLsid.getNamespacePrefix()))
            return new DefaultValueType[] { DefaultValueType.FIXED_EDITABLE, DefaultValueType.FIXED_NON_EDITABLE };
        return super.getDefaultValueOptions(domain);
    }

    @Override
    public DefaultValueType getDefaultValueDefault(Domain domain)
    {
        Lsid domainLsid = new Lsid(domain.getTypeURI());
        if (ExpProtocol.ASSAY_DOMAIN_DATA.equals(domainLsid.getNamespacePrefix()))
            return DefaultValueType.FIXED_EDITABLE;
        return super.getDefaultValueDefault(domain);
    }

    @Override
    public List<Pair<Domain, Map<DomainProperty, Object>>> createDefaultDomains(Container c, User user)
    {
        List<Pair<Domain, Map<DomainProperty, Object>>> result = super.createDefaultDomains(c, user);

        Pair<Domain, Map<DomainProperty, Object>> resultDomain = createResultDomain(c);
        if (resultDomain != null)
            result.add(resultDomain);

        return result;
    }

    protected Pair<Domain, Map<DomainProperty, Object>> createResultDomain(Container c)
    {
        String lsid = getPresubstitutionLsid(ExpProtocol.ASSAY_DOMAIN_DATA);
        Domain resultDomain = PropertyService.get().createDomain(c, lsid, RESULT_DOMAIN_NAME);
        resultDomain.setDescription("Define the results fields for this assay design. The user is prompted for these fields for individual rows within the imported run, typically done as a file upload.");

        for (ResultDomainProperty rdp : RESULT_DOMAIN_PROPERTIES.values())
        {
            DomainProperty dp = addProperty(resultDomain, rdp.name, rdp.label, rdp.type, rdp.description);
            if (rdp.format != null)
                dp.setFormat(rdp.format);
            PropertyDescriptor pd = dp.getPropertyDescriptor();
            pd.setInputLength(rdp.inputLength);
        }

        return new Pair<>(resultDomain, Collections.emptyMap());
    }

    @Override
    protected Pair<Domain, Map<DomainProperty, Object>> createRunDomain(Container c, User user)
    {
        Pair<Domain, Map<DomainProperty, Object>> result = super.createRunDomain(c, user);
        Domain domain = result.first;
        if (domain.getPropertyByName(AbstractAssayProvider.DATE_PROPERTY_NAME) == null)
        {
            addProperty(domain, AbstractAssayProvider.DATE_PROPERTY_NAME, AbstractAssayProvider.DATE_PROPERTY_CAPTION, PropertyType.DATE_TIME, "Date the assay was run.  If not manually entered, the date will be read from the guava assay file.");
        }
        return result;
    }

    @Override
    public List<ParticipantVisitResolverType> getParticipantVisitResolverTypes()
    {
        return Collections.emptyList();
    }

    @Override
    public DataExchangeHandler createDataExchangeHandler()
    {
        return new ViabilityDataExchangeHandler();
    }

    @Override
    public Long getResultRowCount(List<? extends ExpProtocol> protocols)
    {
        return new TableSelector(ViabilitySchema.getTableInfoResults()).getRowCount();
    }

    @Override
    public ActionURL getImportURL(Container container, ExpProtocol protocol)
    {
        return PageFlowUtil.urlProvider(AssayUrls.class).getProtocolURL(container, protocol, ViabilityAssayUploadWizardAction.class);
    }

    @Override
    public ModelAndView createResultsView(ViewContext context, ExpProtocol protocol, BindException errors)
    {
        return new AssayResultsView(protocol, false, errors)
        {
            @Override
            protected ModelAndView createHeaderView(QueryView queryView, boolean minimizeLinks, AssayProvider provider, ExpProtocol protocol)
            {
                return new ViabilityDetailsHeaderView(protocol, provider, minimizeLinks, queryView.getTable().getContainerFilter());
            }
        };
    }

    private class ViabilityDetailsHeaderView extends AssayHeaderView
    {
        public ViabilityDetailsHeaderView(ExpProtocol protocol, AssayProvider provider, boolean minimizeLinks, ContainerFilter containerFilter)
        {
            super(protocol, provider, minimizeLinks, true, containerFilter);
        }

        @Override
        public List<NavTree> getLinks()
        {
            List<NavTree> links = super.getLinks();
            AssayProvider provider = getProvider();
            ExpProtocol protocol = getProtocol();

            Container c = getViewContext().getContainer();
            User user = getViewContext().getUser();

            // UCK. Getting query filter parameter from url.
            PropertyValue pv = getViewContext().getBindPropertyValues().getPropertyValue("Data.Run/RowId~eq");
            if (pv != null && pv.getValue() != null)
            {
                Object value = pv.getValue();

                int runId = 0;
                if (value instanceof Integer)
                    runId = ((Integer)value).intValue();
                else if (value instanceof String)
                    try
                    {
                        runId = Integer.parseInt((String)value);
                    }
                    catch (NumberFormatException ignored) { }

                boolean canInsert = c.hasPermission(user, InsertPermission.class);
                boolean canDelete = c.hasPermission(user, DeletePermission.class);
                if (canInsert)
                {
                    links.add(new NavTree(AbstractAssayProvider.IMPORT_DATA_LINK_NAME, provider.getImportURL(c, protocol)));

                    if (runId > 0)
                    {
                        ActionURL reRunURL = getImportURL(c, protocol);
                        reRunURL.addParameter("reRunId", runId);

                        links.add(new NavTree("rerun", reRunURL));

                        if (canDelete)
                        {
                            ActionURL deleteReRunURL = reRunURL.clone();
                            deleteReRunURL.addParameter("delete", "true");
                            links.add(new NavTree("delete and rerun", deleteReRunURL));
                        }
                    }
                }
            }

            // Force recalc of all specimen aggregates (mostly for testing)
            if (user.hasSiteAdminPermission())
            {
                ActionURL url = new ActionURL(ViabilityController.RecalculateSpecimenAggregatesAction.class, c);
                url.addParameter("rowId", protocol.getRowId());
                url.addReturnUrl(getViewContext().getActionURL());

                links.add(new NavTree("recalc specimen aggregates", url));
            }

            return links;
        }
    }

    @Override
    public PipelineProvider getPipelineProvider()
    {
        return new AssayPipelineProvider(ViabilityModule.class,
                new PipelineProvider.FileTypesEntryFilter(new FileType(".csv")), this, "Import Viability");
    }

    @Override
    public List<AssayDataCollector> getDataCollectors(@Nullable Map<String, org.labkey.vfs.FileLike> uploadedFiles, AssayRunUploadForm context)
    {
        ViabilityAssayRunUploadForm form = (ViabilityAssayRunUploadForm)context;
        if (form.getReRunId() != null && !form.isDelete())
        {
            // 10684 : When performing a re-run (without delete), set the initially selected collector to the file upload collector.
            // By passing an empty set of previously uploaded files, the PreviouslyUploadedDataCollector will be added
            // to the list, but won't be visible.  The FileUploadDataCollector will be first in the list of visible
            // collectors and will therefore be selected in the AssayDataCollectorDisplayColumn's dataUpload.jsp.
            return super.getDataCollectors(Collections.emptyMap(), context, false);
        }
        else
        {
            return super.getDataCollectors(uploadedFiles, context, true);
        }
    }
}
