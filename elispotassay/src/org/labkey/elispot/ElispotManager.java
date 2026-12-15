/*
 * Copyright (c) 2008-2026 LabKey Corporation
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
package org.labkey.elispot;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.labkey.api.assay.AbstractAssayProvider;
import org.labkey.api.collections.ConcurrentCaseInsensitiveSortedMap;
import org.labkey.api.data.Container;
import org.labkey.api.data.DbSchema;
import org.labkey.api.data.DbSchemaType;
import org.labkey.api.data.DbScope;
import org.labkey.api.data.Filter;
import org.labkey.api.data.SQLFragment;
import org.labkey.api.data.SimpleFilter;
import org.labkey.api.data.Table;
import org.labkey.api.data.TableInfo;
import org.labkey.api.data.TableSelector;
import org.labkey.api.exp.api.ExpData;
import org.labkey.api.exp.api.ExpProtocol;
import org.labkey.api.exp.api.ExpRun;
import org.labkey.api.exp.api.ExperimentService;
import org.labkey.api.exp.api.StorageProvisioner;
import org.labkey.api.exp.property.Domain;
import org.labkey.api.query.FieldKey;
import org.labkey.api.security.User;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class ElispotManager
{
    private static final Logger _log = LogManager.getLogger(ElispotManager.class);
    private static final ElispotManager _instance = new ElispotManager();

    public static final String ELISPOT_RUNDATA_TABLE_NAME = "rundata";

    private ElispotManager()
    {
    }

    public static ElispotManager get()
    {
        return _instance;
    }

    public static DbSchema getSchema()
    {
        return DbSchema.get(ElispotProtocolSchema.ELISPOT_DBSCHEMA_NAME, DbSchemaType.Module);
    }

    public static TableInfo getTableInfoElispotRunData()
    {
        return getSchema().getTable(ELISPOT_RUNDATA_TABLE_NAME);
    }

    @NotNull
    public static TableInfo getTableInfoElispotAntigen(ExpProtocol protocol)
    {
        Domain domain = AbstractAssayProvider.getDomainByPrefix(protocol, ElispotAssayProvider.ASSAY_DOMAIN_ANTIGEN_WELLGROUP, false);
        if (null != domain)
            return StorageProvisioner.createTableInfo(domain);
        throw new IllegalStateException("Domain not found for protocol: " + protocol.getName());
    }

    public void insertRunDataRow(User user, Map<String, Object> fields)
    {
        Table.insert(user, getTableInfoElispotRunData(), fields);
    }

    @Nullable
    public RunDataRow getRunDataRow(long rowId)
    {
        Filter filter = new SimpleFilter(FieldKey.fromString("RowId"), rowId);
        return new TableSelector(getTableInfoElispotRunData()).getObject(filter, RunDataRow.class);
    }

    @NotNull
    public List<RunDataRow> getRunDataRows(String dataRowLsid, Container container)
    {
        // dataRowLsid is the objectUri column
        SimpleFilter filter = makeRunDataContainerClause(container);
        filter.addCondition(FieldKey.fromString("ObjectUri"), dataRowLsid);
        return getRunDataRows(filter);
    }

    @Nullable
    @Deprecated
    public RunDataRow getRunDataRow(String dataRowLsid, Container container)
    {
        // dataRowLsid is the objectUri column
        SimpleFilter filter = makeRunDataContainerClause(container);
        filter.addCondition(FieldKey.fromString("ObjectUri"), dataRowLsid);
        return getRunDataRow(filter);
    }

    @Nullable
    @Deprecated
    private RunDataRow getRunDataRow(Filter filter)
    {
        List<RunDataRow> runDataRows = new TableSelector(getTableInfoElispotRunData(), filter, null).getArrayList(RunDataRow.class);
        if (!runDataRows.isEmpty())
            return runDataRows.getFirst();
        return null;
    }

    @NotNull
    private List<RunDataRow> getRunDataRows(Filter filter)
    {
        return new TableSelector(getTableInfoElispotRunData(), filter, null).getArrayList(RunDataRow.class);
    }

    public void updateRunDataRow(User user, Map<String, Object> fields)
    {
        Table.update(user, getTableInfoElispotRunData(), fields, fields.get("RowId"));
    }

    public void insertAntigenRow(User user, Map<String, Object> fields, ExpProtocol protocol)
    {
        Table.insert(user, getTableInfoElispotAntigen(protocol), fields);
    }

    public void updateAntigenRow(User user, Map<String, Object> fields, ExpProtocol protocol)
    {
        String antigenLsid = fields.get("AntigenLsid").toString();
        fields.remove("AntigenLsid");
        Table.update(user, getTableInfoElispotAntigen(protocol), fields, antigenLsid);
    }

    public Map<String, Set<Integer>> getAntigenHeadings(Container container, TableInfo antigenRunTable)
    {
        final Map<String, Set<Integer>> antigenHeadingMap = new ConcurrentCaseInsensitiveSortedMap<>();
        Set<String> columns = new HashSet<>();
        columns.add("AntigenHeading");
        columns.add("RunId");
        new TableSelector(antigenRunTable, columns, makeRunDataContainerClause(container), null).
            forEachMap(object -> {
                String antigenHeading = (String)object.get("AntigenHeading");
                if (null != antigenHeading)
                {
                    if (!antigenHeadingMap.containsKey(antigenHeading))
                        antigenHeadingMap.put(antigenHeading, new HashSet<>());
                    antigenHeadingMap.get(antigenHeading).add((Integer)object.get("RunId"));
                }
            });
        return antigenHeadingMap;
    }

    public Map<String, Object> getAntigenRow(String antigenLsid, ExpProtocol protocol)
    {
        return new TableSelector(getTableInfoElispotAntigen(protocol), new SimpleFilter(FieldKey.fromString("AntigenLsid"), antigenLsid), null).getMap();
    }

    protected SimpleFilter makeRunDataContainerClause(Container container)
    {
        SQLFragment sql = new SQLFragment()
                .unsafeAppend("RunId IN (")
                .SELECT().unsafeAppend("RowId")
                .FROM().append(ExperimentService.get().getTinfoExperimentRun())
                .WHERE().unsafeAppend("Container = ").appendValue(container)
                .unsafeAppend(")");
        return new SimpleFilter(new SimpleFilter.SQLClause(sql, FieldKey.fromString("RunId")));
    }

    public void deleteRunData(List<ExpData> datas)
    {
        DbScope scope = getSchema().getScope();
        try (DbScope.Transaction transaction = scope.ensureTransaction())
        {
            // Delete all rows based on the runId
            Set<Long> runIds = new HashSet<>();
            for (ExpData data : datas)
            {
                runIds.add(data.getRunId());
            }

            // Since runIds may be from different folders, delete from each separately
            for (var runId : runIds)
            {
                if (null != runId)
                {
                    ExpRun run = ExperimentService.get().getExpRun(runId);
                    if (null != run)
                    {
                        ExpProtocol protocol = run.getProtocol();
                        // GH Issue 1612: the antigen domain is gone if the module was removed and later restored
                        Domain antigenDomain = null != protocol ? AbstractAssayProvider.getDomainByPrefix(protocol, ElispotAssayProvider.ASSAY_DOMAIN_ANTIGEN_WELLGROUP, false) : null;
                        if (null != antigenDomain)
                            Table.delete(StorageProvisioner.createTableInfo(antigenDomain), new SimpleFilter(FieldKey.fromString("RunId"), runId));
                    }
                }
            }

            SimpleFilter dataIdFilter = new SimpleFilter(new SimpleFilter.InClause(FieldKey.fromString("RunId"), runIds));
            Table.delete(getTableInfoElispotRunData(), dataIdFilter);

            transaction.commit();
        }
    }
}
