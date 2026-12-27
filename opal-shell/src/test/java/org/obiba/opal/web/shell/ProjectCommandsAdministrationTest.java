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

import jakarta.ws.rs.ForbiddenException;
import org.apache.shiro.subject.Subject;
import org.apache.shiro.util.ThreadContext;
import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.obiba.opal.core.runtime.OpalFileSystemService;
import org.obiba.opal.core.service.ProjectsState;
import org.obiba.opal.fs.impl.DefaultOpalFileSystem;
import org.obiba.opal.shell.CommandRegistry;
import org.obiba.opal.web.model.Commands;
import org.obiba.opal.web.support.ConflictingRequestException;
import org.obiba.opal.web.support.InvalidRequestException;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.mockito.Matchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class ProjectCommandsAdministrationTest {

  @Rule
  public final TemporaryFolder tmp = new TemporaryFolder();

  @After
  public void tearDown() {
    ThreadContext.unbindSubject();
  }

  @Test
  public void test_backup_and_restore_are_for_project_administrators() {
    // all the permissions but the one on the project itself
    Subject subject = mock(Subject.class);
    when(subject.isPermitted(anyString())).thenReturn(true);
    when(subject.isPermitted("rest:/project/p:POST")).thenReturn(false);
    ThreadContext.bind(subject);
    assertThrows(ForbiddenException.class, this::backup);
    assertThrows(ForbiddenException.class, this::restore);

    // then stopped by the state of the project
    when(subject.isPermitted("rest:/project/p:POST")).thenReturn(true);
    assertThrows(ConflictingRequestException.class, this::backup);
    assertThrows(ConflictingRequestException.class, this::restore);
  }

  @Test
  public void test_archive_permission_is_checked_on_the_resolved_path() {
    // permissions are matched by path prefix
    Subject subject = mock(Subject.class);
    when(subject.isPermitted(anyString())).thenAnswer(invocation -> {
      String permission = (String) invocation.getArguments()[0];
      return permission.equals("rest:/project/p:POST") || permission.startsWith("rest:/files/home/alice/");
    });
    ThreadContext.bind(subject);
    OpalFileSystemService files = mock(OpalFileSystemService.class);
    when(files.getFileSystem()).thenReturn(new DefaultOpalFileSystem(tmp.getRoot().getAbsolutePath()));

    for (String path : List.of("/home/bob/b", "/home/alice/../bob/b", "/home/alice/%2e%2e/bob/b")) {
      assertEquals("FileWriteNotAuthorized", assertThrows(InvalidRequestException.class, () -> backup(files, path)).getMessage());
      assertEquals("FileReadNotAuthorized", assertThrows(InvalidRequestException.class, () -> restore(files, path)).getMessage());
    }
    // goes on to launching the command
    assertEquals("launched", assertThrows(IllegalStateException.class, () -> backup(files, "/home/alice/x/../b")).getMessage());
    assertEquals("launched", assertThrows(IllegalStateException.class, () -> restore(files, "/home/alice/x/../b")).getMessage());
  }

  private void backup(OpalFileSystemService files, String archive) {
    ProjectCommandsBackupResource resource = new ProjectCommandsBackupResource();
    resource.name = "p";
    resource.setProjectsState(mock(ProjectsState.class));
    resource.setOpalFileSystemService(files);
    resource.setCommandRegistry(launching());
    resource.backupProject(Commands.BackupCommandOptionsDto.newBuilder().setArchive(archive).build());
  }

  private void restore(OpalFileSystemService files, String archive) {
    ProjectCommandsRestoreResource resource = new ProjectCommandsRestoreResource();
    resource.name = "p";
    resource.setProjectsState(mock(ProjectsState.class));
    resource.setOpalFileSystemService(files);
    resource.setCommandRegistry(launching());
    resource.restoreProject(Commands.RestoreCommandOptionsDto.newBuilder().setArchive(archive).build());
  }

  private static CommandRegistry launching() {
    CommandRegistry registry = mock(CommandRegistry.class);
    when(registry.newCommand(anyString())).thenThrow(new IllegalStateException("launched"));
    return registry;
  }

  private void backup() {
    ProjectCommandsBackupResource resource = new ProjectCommandsBackupResource();
    resource.name = "p";
    resource.setProjectsState(loading());
    resource.backupProject(Commands.BackupCommandOptionsDto.newBuilder().setArchive("/projects/p/b").build());
  }

  private void restore() {
    ProjectCommandsRestoreResource resource = new ProjectCommandsRestoreResource();
    resource.name = "p";
    resource.setProjectsState(loading());
    resource.restoreProject(Commands.RestoreCommandOptionsDto.newBuilder().setArchive("/projects/p/b.zip").build());
  }

  private static ProjectsState loading() {
    ProjectsState state = mock(ProjectsState.class);
    when(state.getProjectState("p")).thenReturn(ProjectsState.State.LOADING.name());
    return state;
  }
}
