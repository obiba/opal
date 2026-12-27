/*
 * Copyright (c) 2026 OBiBa. All rights reserved.
 *
 * This program and the accompanying materials
 * are made available under the terms of the GNU Public License v3.0.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package org.obiba.opal.web.shell;

import com.google.common.collect.ImmutableSet;
import jakarta.ws.rs.core.Response;
import org.apache.shiro.subject.Subject;
import org.apache.shiro.util.ThreadContext;
import org.easymock.Capture;
import org.easymock.EasyMock;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.obiba.magma.MagmaEngine;
import org.obiba.magma.support.StaticDatasource;
import org.obiba.opal.core.service.ProjectsState;
import org.obiba.opal.shell.CommandRegistry;
import org.obiba.opal.shell.commands.Command;
import org.obiba.opal.shell.commands.options.CopyCommandOptions;
import org.obiba.opal.web.model.Commands.CopyCommandOptionsDto;
import org.obiba.opal.web.model.Commands.ExportCommandOptionsDto;
import org.obiba.opal.web.support.InvalidRequestException;

import java.util.HashSet;
import java.util.Set;

import static org.easymock.EasyMock.*;
import static org.fest.assertions.api.Assertions.assertThat;
import static org.junit.Assert.fail;

public class ProjectCommandsTablesAccessTest {

  private final Set<String> permissions = new HashSet<>();

  private final Capture<CopyCommandOptions> launched = EasyMock.newCapture();

  @Before
  public void setUp() {
    MagmaEngine.get().shutdown();
    addDatasource("src", "a", "b");
    addDatasource("dest", "b");
    Subject subject = createMock(Subject.class);
    expect(subject.isPermitted(anyObject(String.class)))
        .andStubAnswer(() -> permissions.contains((String) getCurrentArguments()[0]));
    replay(subject);
    ThreadContext.bind(subject);
  }

  @After
  public void tearDown() {
    ThreadContext.unbindSubject();
    MagmaEngine.get().shutdown();
  }

  @Test
  public void exportOfASourceRequiresTheValuesOfEachTable() {
    allowValues("a");
    assertRefused("AccessDeniedToTableValues", () -> export(ExportCommandOptionsDto.newBuilder().setSource("src")));

    allowValues("b");
    export(ExportCommandOptionsDto.newBuilder().setSource("src"));
    assertLaunchedWith("src.a", "src.b");
  }

  @Test
  public void copyOfASourceRequiresTheValuesOfEachTable() {
    allowValues("a");
    allowImport();
    allowOverwrite("b");
    assertRefused("AccessDeniedToTableValues", () -> copy(CopyCommandOptionsDto.newBuilder().setSource("src")));
  }

  @Test
  public void copyOfASourceRequiresToWriteInTheDestination() {
    allowValues("a", "b");
    assertRefused("DataWriteNotAuthorized", () -> copy(CopyCommandOptionsDto.newBuilder().setSource("src")));

    allowImport();
    assertRefused("TableWriteNotAuthorized", () -> copy(CopyCommandOptionsDto.newBuilder().setSource("src")));

    allowOverwrite("b");
    copy(CopyCommandOptionsDto.newBuilder().setSource("src"));
    assertLaunchedWith("src.a", "src.b");
  }

  @Test
  public void copyOfTablesDoesNotOverwriteAnExistingTableWithoutPermission() {
    allowValues("a", "b");
    allowImport();
    assertRefused("TableWriteNotAuthorized", () -> copy(CopyCommandOptionsDto.newBuilder().addTables("src.b")));
    assertRefused("TableWriteNotAuthorized",
        () -> copy(CopyCommandOptionsDto.newBuilder().addTables("src.a").setDestinationTableName("b")));
    // the new name does not apply to several tables
    assertRefused("TableWriteNotAuthorized",
        () -> copy(CopyCommandOptionsDto.newBuilder().setSource("src").setDestinationTableName("c")));

    copy(CopyCommandOptionsDto.newBuilder().addTables("src.b").setDestinationTableName("c"));
    assertLaunchedWith("src.b");
  }

  @Test
  public void exportToAProjectDoesNotOverwriteAnExistingTableWithoutPermission() {
    allowValues("b");
    allowImport();
    assertRefused("TableWriteNotAuthorized",
        () -> export(ExportCommandOptionsDto.newBuilder().addTables("src.b").setDestination("dest")));
  }

  private void addDatasource(String name, String... tables) {
    StaticDatasource datasource = new StaticDatasource(name);
    MagmaEngine.get().addDatasource(datasource);
    for (String table : tables) datasource.createWriter(table, "Participant");
  }

  private void allowValues(String... tables) {
    for (String table : tables) permissions.add("rest:/datasource/src/table/" + table + "/valueSet:GET:GET/GET");
  }

  private void allowImport() {
    permissions.add("rest:/project/dest/commands/_import:POST");
  }

  private void allowOverwrite(String table) {
    permissions.add("rest:/datasource/dest/table/" + table + ":DELETE");
  }

  private void copy(CopyCommandOptionsDto.Builder options) {
    ProjectCommandsCopyResource resource = new ProjectCommandsCopyResource() {
      @Override
      protected Response launchCommand(String name, Command<?> command) {
        return null;
      }
    };
    resource.name = "src";
    prepare(resource).copyData(options.setDestination("dest").build());
  }

  private void export(ExportCommandOptionsDto.Builder options) {
    ProjectCommandsExportResource resource = new ProjectCommandsExportResource() {
      @Override
      protected Response launchCommand(String name, Command<?> command) {
        return null;
      }
    };
    resource.name = "src";
    prepare(resource).exportData(options.build());
  }

  @SuppressWarnings("unchecked")
  private <T extends AbstractProjectCommandsResource> T prepare(T resource) {
    launched.reset();
    ProjectsState state = createMock(ProjectsState.class);
    expect(state.getProjectState("src")).andStubReturn(ProjectsState.State.READY.name());
    Command<CopyCommandOptions> command = createMock(Command.class);
    command.setOptions(capture(launched));
    expectLastCall().asStub();
    CommandRegistry registry = createMock(CommandRegistry.class);
    expect(registry.<CopyCommandOptions>newCommand(anyObject(String.class))).andStubReturn(command);
    replay(state, command, registry);
    resource.setProjectsState(state);
    resource.setCommandRegistry(registry);
    return resource;
  }

  private void assertLaunchedWith(String... tables) {
    assertThat(launched.getValue().isSource()).isFalse();
    assertThat(ImmutableSet.copyOf(launched.getValue().getTables())).isEqualTo(ImmutableSet.copyOf(tables));
  }

  private void assertRefused(String status, Runnable request) {
    try {
      request.run();
    } catch (InvalidRequestException e) {
      assertThat(e.getMessage()).isEqualTo(status);
      assertThat(launched.hasCaptured()).isFalse();
      return;
    }
    fail("Expected " + status);
  }
}
