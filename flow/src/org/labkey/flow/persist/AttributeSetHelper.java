/*
 * Copyright (c) 2011-2026 LabKey Corporation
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
package org.labkey.flow.persist;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.Nullable;
import org.labkey.api.collections.LongHashMap;
import org.labkey.api.data.Container;
import org.labkey.api.data.DbScope;
import org.labkey.api.data.SQLFragment;
import org.labkey.api.data.SqlSelector;
import org.labkey.api.data.Table;
import org.labkey.api.exp.api.ExpData;
import org.labkey.api.security.User;
import org.labkey.api.util.UnexpectedException;
import org.labkey.flow.analysis.model.FlowException;
import org.labkey.flow.analysis.web.GraphSpec;
import org.labkey.flow.analysis.web.StatisticSpec;

import java.net.URI;
import java.net.URISyntaxException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Static helper methods for reading and saving AttributeSet to/from the database.
 */
public class AttributeSetHelper
{
    private static final Logger LOG = LogManager.getLogger(AttributeSetHelper.class);


    public static AttributeSet fromData(ExpData data)
    {
        return fromData(data, false);
    }

    public static AttributeSet fromData(ExpData data, boolean includeGraphBytes)
    {
        AttrObject obj = FlowManager.get().getAttrObject(data);
        if (obj == null)
            return null;
        try
        {
            URI uri = null;
            if (obj.getUri() != null)
            {
                uri = new URI(obj.getUri());
            }
            AttributeSet ret = new AttributeSet(ObjectType.fromTypeId(obj.getTypeId()), uri);
            loadFromDb(ret, obj, includeGraphBytes);
            return ret;
        }
        catch (URISyntaxException use)
        {
            throw UnexpectedException.wrap(use);
        }
    }


    /**
     * Called outside of any transaction, ensures that the necessary entries have been added to the flow.*Attr
     * tables.  That way, we never have to deal with transactions being rolled back and having to remove attribute
     * names from the cache, or two threads each trying to insert the same attribute name.
     */
    public static void prepareForSave(String sampleLabel, AttributeSet attrs, Container c, boolean clearCache)
    {
        //LOG.info("+prepareForSave");
        ensureKeywordNames(sampleLabel, attrs, c, attrs.getKeywordNamesWithoutAliases());
        ensureStatisticNames(sampleLabel, attrs, c, attrs.getStatisticNamesWithoutAliases());
        ensureGraphNames(sampleLabel, attrs, c, attrs.getGraphNamesWithoutAliases());
        if (clearCache)
            AttributeCache.uncacheAllAfterCommit(c);
        //LOG.info("-prepareForSave");
    }

    private static void ensureKeywordNames(String sampleLabel, AttributeSet attrs, Container c, Collection<String> specs)
    {
        for (String spec : specs)
        {
            FlowManager.get().ensureKeywordNameAndAliases(c, sampleLabel, spec, attrs.getKeywordAliases(spec), false);
        }
    }

    private static void ensureStatisticNames(String sampleLabel, AttributeSet attrs, Container c, Collection<StatisticSpec> specs)
    {
        for (StatisticSpec spec : specs)
        {
            String s = spec.toString();
            FlowManager.get().ensureStatisticNameAndAliases(c, sampleLabel, s, attrs.getStatisticAliases(spec), false);
        }
    }

    private static void ensureGraphNames(String sampleLabel, AttributeSet attrs, Container c, Collection<GraphSpec> specs)
    {
        for (GraphSpec spec : specs)
        {
            String s = spec.toString();
            FlowManager.get().ensureGraphNameAndAliases(c, sampleLabel, s, attrs.getGraphAliases(spec), false);
        }
    }

    public static void save(AttributeSet attrs, User user, ExpData data) throws SQLException
    {
        save(attrs, user, data, null);
    }

    public static void save(AttributeSet attrs, User user, ExpData data, @Nullable Logger log) throws SQLException
    {
        prepareForSave(data.getName(), attrs, data.getContainer(), true); // TODO: is clearing the cache here correct?
        doSave(attrs, user, data, log);
    }

    // NOTE: uncaches on transaction post-commit
    public static void doSave(AttributeSet attrs, User user, ExpData data, @Nullable Logger log) throws SQLException
    {
        if (log == null)
            log = LOG;

        //LOG.info("+doSave");
        FlowManager mgr = FlowManager.get();
        try (DbScope.Transaction transaction = mgr.getSchema().getScope().ensureTransaction())
        {
            Container c = data.getContainer();
            
            AttrObject obj = mgr.createAttrObject(data, attrs.getType(), attrs.getURI());
            Map<String, String> keywords = attrs.getKeywords();
            if (!keywords.isEmpty())
            {
                String sql = "INSERT INTO " + mgr.getTinfoKeyword() + " (ObjectId, KeywordId, OriginalKeywordId, Value) VALUES (?,?,?,?)";
                List<List<?>> paramsList = new ArrayList<>();
                for (Map.Entry<String, String> entry : keywords.entrySet())
                {
                    AttributeCache.Entry<?, ?> a = AttributeCache.KEYWORDS.byAttribute(c, entry.getKey());
                    assert a != null : "parepareForSave should have created an entry";
                    long preferredId = a.getAliasedId() == null ? a.getRowId() : a.getAliasedId();
                    long originalId = a.getRowId();
                    paramsList.add(Arrays.asList(obj.getRowId(), preferredId, originalId, entry.getValue()));
                }
                Table.batchExecute(mgr.getSchema(), sql, paramsList);
            }

            Map<StatisticSpec, Double> statistics = attrs.getStatistics();
            if (!statistics.isEmpty())
            {
                // Issue 41225: flow: import failure for duplicate aliased statistics
                // Track the list of statistics and values for each preferredId key.
                // If there is a duplicate statistic (e.g., two stats that are aliased) verify they have the same value.
                Map<Long, List<Map.Entry<StatisticSpec, Double>>> valuesForPreferredId = new LongHashMap<>();

                String sql = "INSERT INTO " + mgr.getTinfoStatistic() + " (ObjectId, StatisticId, OriginalStatisticId, Value) VALUES (?,?,?,?)";
                List<List<?>> paramsList = new ArrayList<>();
                for (Map.Entry<StatisticSpec, Double> entry : statistics.entrySet())
                {
                    AttributeCache.Entry<?, ?> a = AttributeCache.STATS.byAttribute(c, entry.getKey());
                    assert a != null : "parepareForSave should have created an entry";
                    long preferredId = a.getAliasedId() == null ? a.getRowId() : a.getAliasedId();
                    long originalId = a.getRowId();

                    var duplicateValues = valuesForPreferredId.computeIfAbsent(preferredId, (k) -> new ArrayList<>());
                    if (duplicateValues.isEmpty())
                    {
                        duplicateValues.add(entry);
                        paramsList.add(Arrays.<Object>asList(obj.getRowId(), preferredId, originalId, entry.getValue()));
                    }
                    else
                    {
                        duplicateValues.add(entry);

                        // Throw if the duplicates don't have identical values
                        boolean valuesIdentical = true;
                        StringBuilder sb = new StringBuilder("Duplicate statistics found for '" + data.getName() + "' (" + obj.getRowId() + "):");
                        for (Map.Entry<StatisticSpec, Double> dup : duplicateValues) {
                            sb.append("\n  '").append(dup.getKey()).append("' with value ").append(dup.getValue());
                            if (!dup.getValue().equals(entry.getValue()))
                                valuesIdentical = false;
                        }
                        if (valuesIdentical)
                            log.warn(sb.toString());
                        else
                            throw new FlowException(sb.toString());
                    }
                }
                Table.batchExecute(mgr.getSchema(), sql, paramsList);
            }

            Map<GraphSpec, byte[]> graphs = attrs.getGraphs();
            if (!graphs.isEmpty())
            {
                String sql = "INSERT INTO " + mgr.getTinfoGraph() + " (ObjectId, GraphId, OriginalGraphId, Data) VALUES (?, ?, ?, ?)";
                List<List<?>> paramsList = new ArrayList<>();
                for (Map.Entry<GraphSpec, byte[]> entry : graphs.entrySet())
                {
                    AttributeCache.Entry<?, ?> a = AttributeCache.GRAPHS.byAttribute(c, entry.getKey());
                    assert a != null : "parepareForSave should have created an entry";
                    long preferredId = a.getAliasedId() == null ? a.getRowId() : a.getAliasedId();
                    long originalId = a.getRowId();
                    paramsList.add(Arrays.asList(obj.getRowId(), preferredId, originalId, entry.getValue()));
                }
                Table.batchExecute(mgr.getSchema(), sql, paramsList);
            }
            transaction.commit();
        }
        finally
        {
            AttributeCache.uncacheAllAfterCommit(data.getContainer());
            //LOG.info("-doSave");
        }

    }

    private static void loadFromDb(final AttributeSet attrs, AttrObject obj, final boolean includeGraphBytes)
    {
        FlowManager mgr = FlowManager.get();
        int rowId = obj.getRowId();

        SQLFragment sqlKeywords = SQLFragment.unsafe("SELECT flow.KeywordAttr.name, flow.keyword.KeywordId, flow.keyword.OriginalKeywordId, flow.keyword.value " +
                "FROM flow.keyword " +
                "INNER JOIN flow.KeywordAttr ON flow.keyword.OriginalKeywordId = flow.KeywordAttr.rowid " +
                "WHERE flow.keyword.objectId = ?", rowId);

        final List<Integer> keywordIDs = new ArrayList<>();
        final Map<String, String> keywords = new TreeMap<>();

        new SqlSelector(mgr.getSchema(), sqlKeywords).forEach(rs -> {
            String name = rs.getString(1);
            int preferredId = rs.getInt(2);
            String value = rs.getString(4);

            keywordIDs.add(preferredId);
            keywords.put(name, value);
        });

        attrs.setKeywords(keywords);

        if (!keywordIDs.isEmpty())
        {
            SQLFragment sqlKeywordAliaes = SQLFragment.unsafe("SELECT A.name AS PreferredName, B.Name AS AliasName\n" +
                    "FROM flow.KeywordAttr A\n" +
                    "INNER JOIN flow.KeywordAttr B\n" +
                    "ON A.RowId = B.Id\n" +
                    "AND B.RowId != B.Id\n" +
                    "AND A.RowId").appendInClause(keywordIDs, mgr.getSchema().getSqlDialect());

            new SqlSelector(mgr.getSchema(), sqlKeywordAliaes).forEach(rs -> attrs.addKeywordAlias(rs.getString(1), rs.getString(2)));
        }

        SQLFragment sqlStatistics = SQLFragment.unsafe("SELECT flow.StatisticAttr.name, flow.statistic.StatisticId, flow.statistic.OriginalStatisticId, flow.statistic.value " +
                "FROM flow.statistic " +
                "INNER JOIN flow.StatisticAttr ON flow.statistic.OriginalStatisticId = flow.StatisticAttr.rowid " +
                "WHERE flow.statistic.objectId = ?", rowId);

        final List<Integer> statisticIDs = new ArrayList<>();

        new SqlSelector(mgr.getSchema(), sqlStatistics).forEach(rs -> {
            String name = rs.getString(1);
            int preferredId = rs.getInt(2);
            double value = rs.getDouble(4);

            statisticIDs.add(preferredId);
            attrs.setStatistic(new StatisticSpec(name), value);
        });

        if (!statisticIDs.isEmpty())
        {
            SQLFragment sqlStatisticAliaes = SQLFragment.unsafe("SELECT A.name AS PreferredName, B.Name AS AliasName\n" +
                    "FROM flow.StatisticAttr A\n" +
                    "INNER JOIN flow.StatisticAttr B\n" +
                    "ON A.RowId = B.Id\n" +
                    "AND B.RowId != B.Id\n" +
                    "AND A.RowId").appendInClause(statisticIDs, mgr.getSchema().getSqlDialect());

            new SqlSelector(mgr.getSchema(), sqlStatisticAliaes).forEach(rs -> attrs.addStatisticAlias(new StatisticSpec(rs.getString(1)), new StatisticSpec(rs.getString(2))));
        }

        SQLFragment sqlGraphs;

        if (!includeGraphBytes)
        {
            sqlGraphs = SQLFragment.unsafe("SELECT flow.GraphAttr.name, flow.graph.GraphId, flow.graph.OriginalGraphId " +
                    "FROM flow.graph " +
                    "INNER JOIN flow.GraphAttr ON flow.graph.OriginalGraphId = flow.GraphAttr.rowid " +
                    "WHERE flow.graph.objectid = ?", rowId);
        }
        else
        {
            sqlGraphs = SQLFragment.unsafe("SELECT flow.GraphAttr.name, flow.graph.GraphId, flow.graph.OriginalGraphId, flow.graph.data " +
                    "FROM flow.graph " +
                    "INNER JOIN flow.GraphAttr ON flow.graph.OriginalGraphId = flow.GraphAttr.rowid " +
                    "WHERE flow.graph.objectid = ?", rowId);
        }

        final List<Integer> graphIDs = new ArrayList<>();

        new SqlSelector(mgr.getSchema(), sqlGraphs).forEach(rs -> {
            String name = rs.getString(1);
            int preferredId = rs.getInt(2);

            graphIDs.add(preferredId);
            if (!includeGraphBytes)
            {
                attrs.setGraph(new GraphSpec(name), null);
            }
            else
            {
                byte[] value = rs.getBytes(4);
                attrs.setGraph(new GraphSpec(name), value);
            }

        });

        if (!graphIDs.isEmpty())
        {
            SQLFragment sqlGraphAliaes = SQLFragment.unsafe("SELECT A.name AS PreferredName, B.Name AS AliasName\n" +
                    "FROM flow.GraphAttr A\n" +
                    "INNER JOIN flow.GraphAttr B\n" +
                    "ON A.RowId = B.Id\n" +
                    "AND B.RowId != B.Id\n" +
                    "AND A.RowId").appendInClause(graphIDs, mgr.getSchema().getSqlDialect());

            new SqlSelector(mgr.getSchema(), sqlGraphAliaes).forEach(rs -> attrs.addGraphAlias(new GraphSpec(rs.getString(1)), new GraphSpec(rs.getString(2))));
        }
    }
}
