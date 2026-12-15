/*
 * Copyright (c) 2024-2026 LabKey Corporation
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
package org.labkey.ms2.protein.tools;

import org.jetbrains.annotations.Nullable;
import org.labkey.api.data.SQLFragment;
import org.labkey.api.data.SqlSelector;
import org.labkey.api.protein.ProteinSchema;

import java.util.List;

public class GoHelpers
{
    private static String getGODefinitionFromId(int id)
    {
        SQLFragment sql = new SQLFragment()
                .SELECT().unsafeAppend("TermDefinition")
                .FROM().append(ProteinSchema.getTableInfoGoTermDefinition())
                .WHERE().unsafeAppend("TermId = ?", id);
        return new SqlSelector(ProteinSchema.getSchema(), sql).getObject(String.class);
    }

    public static String getGODefinitionFromAcc(String acc)
    {
        return getGODefinitionFromId(getGOIdFromAcc(acc));
    }

    public static int getGOIdFromAcc(String acc)
    {
        SQLFragment sql = new SQLFragment()
                .SELECT().unsafeAppend("Id")
                .FROM().append(ProteinSchema.getTableInfoGoTerm())
                .WHERE().unsafeAppend("Acc = ?", acc);
        Integer goId = new SqlSelector(ProteinSchema.getSchema(), sql).getObject(Integer.class);

        return (null == goId ? 0 : goId);
    }

    public enum GoTypes
    {
        CELL_LOCATION {
            public String toString()
            {
                return "Cellular Location";
            }
        },
        FUNCTION {
            public String toString()
            {
                return "Molecular Function";
            }
        },
        PROCESS {
            public String toString()
            {
                return "Metabolic Process";
            }
        },
        ALL {
            public String toString()
            {
                return "All GO Ontologies";
            }
        }
    }

    @Nullable
    public static GoTypes GTypeStringToEnum(String label)
    {
        for (GoTypes g : GoTypes.values())
        {
            if (g.toString().equals(label)) return g;
        }
        return null;
    }

    public static int gTypeC = 0;
    public static int gTypeF = 0;
    public static int gTypeP = 0;

    public static int getgTypeC()
    {
        if (gTypeC == 0) getGOTypes();
        return gTypeC;
    }

    public static int getgTypeF()
    {
        if (gTypeF == 0) getGOTypes();
        return gTypeF;
    }

    public static int getgTypeP()
    {
        if (gTypeP == 0) getGOTypes();
        return gTypeP;
    }

    private static final Object _lock = new Object();

    protected static void getGOTypes()
    {
        synchronized (_lock)
        {
            if (gTypeC == 0 || gTypeF == 0 || gTypeP == 0)
            {
                SQLFragment sql = new SQLFragment()
                        .SELECT().unsafeAppend("annottypeid, name")
                        .FROM().append(ProteinSchema.getTableInfoAnnotationTypes())
                        .WHERE().unsafeAppend("name IN ('GO_C', 'GO_F', 'GO_P')");
                new SqlSelector(ProteinSchema.getSchema(), sql).forEach(rs -> {
                    int antypeid = rs.getInt(1);
                    String gt = rs.getString(2);
                    if (gt.equals("GO_C"))
                    {
                        gTypeC = antypeid;
                    }
                    if (gt.equals("GO_F"))
                    {
                        gTypeF = antypeid;
                    }
                    if (gt.equals("GO_P"))
                    {
                        gTypeP = antypeid;
                    }
                });
            }
        }
    }

    public static SQLFragment getAnnotTypeWhereClause(GoTypes kind)
    {
        if (kind == null)
        {
            kind = GoTypes.ALL;
        }
        return switch (kind)
        {
            case CELL_LOCATION -> new SQLFragment("AnnotTypeId = ?", getgTypeC());
            case FUNCTION -> new SQLFragment("AnnotTypeId = ?", getgTypeF());
            case PROCESS -> new SQLFragment("AnnotTypeId = ?", getgTypeP());
            case ALL -> new SQLFragment("AnnotTypeId").appendInClause(List.of(getgTypeC(), getgTypeF(), getgTypeP()), ProteinSchema.getSqlDialect());
        };
    }
}
