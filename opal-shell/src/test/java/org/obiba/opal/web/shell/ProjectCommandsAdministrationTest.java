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
import org.junit.Test;
import org.obiba.opal.core.service.ProjectsState;
import org.obiba.opal.web.model.Commands;
import org.obiba.opal.web.support.ConflictingRequestException;

import static org.junit.Assert.assertThrows;
import static org.mockito.Matchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class ProjectCommandsAdministrationTest {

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
