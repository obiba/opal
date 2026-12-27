/*
 * Copyright (c) 2026 OBiBa. All rights reserved.
 *
 * This program and the accompanying materials
 * are made available under the terms of the GNU Public License v3.0.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package org.obiba.opal.shell.commands;

import com.google.common.eventbus.EventBus;
import org.easymock.EasyMock;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.obiba.magma.DatasourceCopierProgressListener;
import org.obiba.magma.MagmaEngine;
import org.obiba.magma.support.DatasourceCopier;
import org.obiba.magma.support.StaticDatasource;
import org.obiba.opal.core.domain.security.SubjectAcl;
import org.obiba.opal.core.service.DataExportService;
import org.obiba.opal.core.service.DataImportService;
import org.obiba.opal.core.service.ProjectsState;
import org.obiba.opal.core.service.security.SubjectAclService;
import org.obiba.opal.shell.OpalShell;
import org.obiba.opal.shell.web.CopyCommandOptionsDtoImpl;
import org.obiba.opal.shell.web.ImportCommandOptionsDtoImpl;
import org.obiba.opal.web.model.Commands.CopyCommandOptionsDto;
import org.obiba.opal.web.model.Commands.ImportCommandOptionsDto;
import org.springframework.context.ApplicationContext;

import java.lang.reflect.Field;
import java.util.List;

import static org.easymock.EasyMock.*;
import static org.fest.assertions.api.Assertions.assertThat;

/**
 * The owner of a copy or import job gets the permissions on the tables created by the job only.
 */
public class TablePermissionGrantTest {

  private final SubjectAclService aclService = createStrictMock(SubjectAclService.class);

  private final ProjectsState state = createNiceMock(ProjectsState.class);

  @Before
  public void setUp() {
    MagmaEngine.get().shutdown();
    StaticDatasource src = new StaticDatasource("src");
    StaticDatasource dest = new StaticDatasource("dest");
    MagmaEngine.get().addDatasource(src);
    MagmaEngine.get().addDatasource(dest);
    src.createWriter("existing", "Participant");
    src.createWriter("created", "Participant");
    dest.createWriter("existing", "Participant");
    // strict: any other grant fails
    aclService.addSubjectPermission("opal", "/datasource/dest/table/created", SubjectAcl.SubjectType.USER.subjectFor("bob"),
        "TABLE_ALL");
    expectLastCall().once();
    replay(aclService, state);
  }

  @After
  public void tearDown() {
    MagmaEngine.get().shutdown();
  }

  @Test
  public void copyGrantsOnCreatedTablesOnly() throws Exception {
    DataExportService exportService = createNiceMock(DataExportService.class);
    expect(exportService.newCopier(anyObject())).andStubReturn(DatasourceCopier.Builder.newCopier());
    exportService.exportTablesToDatasource(anyObject(), anyObject(), anyObject(), anyObject(), anyBoolean(), anyObject());
    expectLastCall().andAnswer(() -> progress((DatasourceCopierProgressListener) getCurrentArguments()[5]));
    ApplicationContext context = createMock(ApplicationContext.class);
    expect(context.getBean(ProjectsState.class)).andStubReturn(state);
    replay(exportService, context);

    CopyCommand command = new CopyCommand();
    setField(command, "applicationContext", context);
    setField(command, "dataExportService", exportService);
    command.setOptions(new CopyCommandOptionsDtoImpl(CopyCommandOptionsDto.newBuilder()
        .setDestination("dest").addAllTables(List.of("src.existing", "src.created")).build()));
    execute(command);
  }

  @Test
  public void importGrantsOnCreatedTablesOnly() throws Exception {
    DataImportService importService = createMock(DataImportService.class);
    importService.importData(EasyMock.<List<String>>anyObject(), anyObject(String.class), anyObject(), anyBoolean(),
        anyBoolean(), anyObject());
    expectLastCall().andAnswer(() -> progress((DatasourceCopierProgressListener) getCurrentArguments()[5]));
    replay(importService);

    ImportCommand command = new ImportCommand();
    setField(command, "projectsState", state);
    setField(command, "dataImportService", importService);
    command.setOptions(new ImportCommandOptionsDtoImpl(ImportCommandOptionsDto.newBuilder()
        .setDestination("dest").addAllTables(List.of("src.existing", "src.created")).build()));
    execute(command);
  }

  private void execute(AbstractCommand<?> command) throws Exception {
    setField(command, "subjectAclService", aclService);
    setField(command, "eventBus", new EventBus());
    command.setShell(createNiceMock(OpalShell.class));
    command.setOwner("bob");
    assertThat(command.execute()).isEqualTo(CommandResultCode.SUCCESS);
    verify(aclService);
  }

  private void setField(AbstractCommand<?> command, String name, Object value) throws Exception {
    Field field = command.getClass().getDeclaredField(name);
    field.setAccessible(true);
    field.set(command, value);
  }

  private Object progress(DatasourceCopierProgressListener listener) {
    // tables are created before the first progress report
    ((StaticDatasource) MagmaEngine.get().getDatasource("dest")).createWriter("created", "Participant");
    listener.status("existing", 1, 1, 100);
    listener.status("created", 1, 1, 100);
    return null;
  }
}
