/*
 * Copyright (c) 2026 OBiBa. All rights reserved.
 *
 * This program and the accompanying materials
 * are made available under the terms of the GNU Public License v3.0.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package org.obiba.opal.r.service;

import com.google.common.eventbus.EventBus;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.obiba.opal.core.service.security.CryptoService;
import org.obiba.opal.r.service.tasks.SubjectRSessions;
import org.obiba.opal.spi.r.ROperation;

import java.io.File;
import java.io.IOException;

import static org.fest.assertions.api.Assertions.assertThat;
import static org.fest.assertions.api.Assertions.fail;
import static org.mockito.Mockito.mock;

public class RWorkspaceNameTest {

  private static final String[] INVALID = { ".", "..", "../other", "../../x", "a/../../other", "a/b", "/a", "a\\b", "a\0b" };

  @Rule
  public TemporaryFolder folder = new TemporaryFolder();

  private File workspaces;

  private File otherFile;

  @Before
  public void setUp() throws IOException {
    workspaces = folder.newFolder("workspaces");
    assertThat(new File(workspaces, "user").mkdirs()).isTrue();
    File other = new File(workspaces, "other");
    assertThat(other.mkdirs()).isTrue();
    otherFile = new File(other, "data.txt");
    assertThat(otherFile.createNewFile()).isTrue();
  }

  @Test
  public void test_plain_names_are_folders_of_the_user() {
    TestSession session = new TestSession("user");
    for (String name : new String[] { "ws", "server1:ws", "my ws.v1", "..ws", "ws.." }) {
      File ws = session.getWorkspace(name);
      assertThat(ws).isEqualTo(new File(workspaces, "user/" + name));
      assertThat(ws.isDirectory()).isTrue();
    }
    assertThat(session.getWorkspace(null).getName()).isEqualTo("sid");
    assertThat(session.getWorkspace("").getName()).isEqualTo("sid");
  }

  @Test
  public void test_other_names_are_refused_before_any_file_or_r_operation() {
    TestSession session = new TestSession("user");
    SubjectRSessions sessions = new SubjectRSessions(mock(CryptoService.class));
    sessions.addRSession(session);
    for (String name : INVALID) {
      assertRefused(name, () -> sessions.saveRSession("sid", name));
      assertRefused(name, () -> sessions.restoreRSession("sid", name));
    }
    assertThat(session.operations).isEqualTo(0);
    assertThat(otherFile.exists()).isTrue();
    assertThat(new File(workspaces, "user").list()).isEmpty();
  }

  @Test
  public void test_user_name_cannot_lead_out_of_the_workspaces() {
    assertRefused("user name", () -> new TestSession("..").getWorkspace("ws"));
    assertThat(new File(folder.getRoot(), "ws").exists()).isFalse();
  }

  private void assertRefused(String name, Runnable action) {
    try {
      action.run();
    } catch (IllegalArgumentException e) {
      return;
    }
    fail("should be refused: " + name);
  }

  private class TestSession extends AbstractRServerSession {

    private int operations = 0;

    private TestSession(String user) {
      super("server", "sid", user, mock(RServerProfile.class), "R", null, new EventBus());
    }

    @Override
    protected File getWorkspaces() {
      return workspaces;
    }

    @Override
    public boolean isClosed() {
      return false;
    }

    @Override
    public void execute(ROperation rop) {
      operations++;
    }
  }
}
