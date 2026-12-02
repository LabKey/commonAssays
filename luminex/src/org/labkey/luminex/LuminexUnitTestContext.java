/*
 * Copyright (c) 2013-2026 LabKey Corporation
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

package org.labkey.luminex;

import org.jetbrains.annotations.NotNull;
import org.labkey.api.collections.CollectionUtils;
import org.labkey.api.data.BaseColumnInfo;
import org.labkey.api.data.ColumnInfo;
import org.labkey.api.exp.api.ExpProtocol;
import org.labkey.api.exp.property.Domain;
import org.labkey.api.exp.property.DomainProperty;
import org.labkey.api.security.User;
import org.labkey.api.assay.actions.AssayRunUploadForm;
import org.labkey.api.assay.pipeline.AssayRunAsyncContext;
import org.labkey.api.view.ActionURL;
import org.labkey.luminex.model.SinglePointControl;
import org.labkey.luminex.model.Titration;
import org.labkey.vfs.FileLike;
import org.labkey.vfs.FileSystemLike;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class LuminexUnitTestContext extends AssayRunUploadForm<LuminexAssayProvider> implements LuminexRunContext
{
    private final List<Titration> _titrations = new ArrayList<>();
    private final List<SinglePointControl> _singlePointControls = new ArrayList<>();

    public LuminexUnitTestContext()
    {
        Titration toAdd = new Titration();
        toAdd.setName("Titration 1");
        toAdd.setQcControl(false);
        toAdd.setOtherControl(true);
        toAdd.setStandard(true);
        toAdd.setUnknown(false);
        _titrations.add(toAdd);

        toAdd.setName("Titration 2");
        _titrations.add(toAdd);

        SinglePointControl toAddSPC = new SinglePointControl();
        toAddSPC.setName("Single Point Control 1");
        _singlePointControls.add(toAddSPC);
    }

    @Override
    public String[] getAnalyteNames()
    {
        String[] ret = new String[2];
        ret[0] = "Analyte 1";   ret[1] = "Analyte 2";
        return ret;
    }

    @Override
    public Map<DomainProperty, String> getAnalyteProperties(String analyteName)
    {
        Map<DomainProperty, String> ret = new HashMap<>();

        ret.put(mockProperty("Name", "Name"), "Name of the Project");

        return ret;
    }

    private static DomainProperty mockProperty(String name, String label)
    {
        Domain domain = mock(Domain.class);
        when(domain.getTypeId()).thenReturn(1);
        DomainProperty domainProperty = mock(DomainProperty.class);
        when(domainProperty.getName()).thenReturn(name);
        when(domainProperty.getLabel()).thenReturn(label);
        when(domainProperty.getPropertyId()).thenReturn(1);
        when(domainProperty.getDomain()).thenReturn(domain);
        return domainProperty;
    }

    @Override
    public ActionURL getActionURL()
    {
        return null;
    }

    @Override
    public Map<DomainProperty, String> getBatchProperties()
    {
        Map<DomainProperty, String> ret = new HashMap<>();

        ret.put(mockProperty("BatchName", "Batch Name"), "Name of the Batch");

        return ret;
    }

    @NotNull
    @Override
    public LuminexAssayProvider getProvider()
    {
        LuminexAssayProvider provider = mock(LuminexAssayProvider.class);
        when(provider.getDataCollectors(any(), any())).thenReturn(Collections.emptyList());
        return provider;
    }

    @Override
    public Map<DomainProperty, String> getRunProperties()
    {
        Map<DomainProperty, String> ret = new HashMap<>();

        ret.put(mockProperty("RunName", "Run Name"), "Name of the Run");

        return ret;
    }

    @Override
    public Map<ColumnInfo, String> getAnalyteColumnProperties(String analyteName)
    {
        Map<ColumnInfo, String> ret = new HashMap<>();
        ColumnInfo item = new BaseColumnInfo("PositivityThreshold");
        ret.put(item, "50.0");
        ColumnInfo item2 = new BaseColumnInfo("NegativeBead");
        ret.put(item2, "Blank (3)");

        return ret;
    }

    @Override
    public Set<String> getTitrationsForAnalyte(String analyteName)
    {
        Set<String> set = new HashSet<>();
       
        if(analyteName.equals("Analyte 1"))
        {
            set.add("Titration 1");
            return set;
        }
        else
        {
            set.add("Titration 2");
            return set;
        }
    }

    @Override
    public List<Titration> getTitrations()
    {
        return _titrations;
    }

    @Override
    public User getUser()
    {
        User user = new User();
        user.setUserId(148841);

        return user;
    }

    @Override
    public String getName()
    {
        return "Log Test";
    }

    @Override
    public String getComments()
    {
        return "Test Comments";
    }

    @Override @NotNull
    public ExpProtocol getProtocol()
    {
        ExpProtocol expProtocol = mock(ExpProtocol.class);
        when(expProtocol.getRowId()).thenReturn(100L);
        when(expProtocol.getName()).thenReturn(AssayRunAsyncContext.UNIT_TESTING_PROTOCOL_NAME);
        return expProtocol;
    }

    @Override @NotNull
    public Map<String, FileLike> getUploadedData()
    {
        Map<String, FileLike> map = CollectionUtils.enforceValueClass(new HashMap<>(), FileLike.class);
        map.put("New File", FileSystemLike.wrapFile(new File("New").getAbsoluteFile()));
        return map;
    }


    @Override
    public List<SinglePointControl> getSinglePointControls()
    {
        return _singlePointControls;
    }

    @Override
    public LuminexExcelParser getParser()
    {
        return null;
    }
}
