/*
 * Copyright (c) 2021 OBiBa. All rights reserved.
 *
 * This program and the accompanying materials
 * are made available under the terms of the GNU Public License v3.0.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package org.obiba.opal.core.cfg;

import com.google.common.base.Charsets;
import com.google.common.collect.ImmutableSet;
import com.google.common.collect.Lists;
import com.thoughtworks.xstream.XStream;
import org.apache.shiro.SecurityUtils;
import org.apache.shiro.subject.Subject;
import org.obiba.core.util.FileUtil;
import org.obiba.core.util.StreamUtil;
import org.obiba.git.command.DeleteFilesCommand;
import org.obiba.git.command.FetchBlobCommand;
import org.obiba.git.command.GitCommandHandler;
import org.obiba.git.command.ReadFilesCommand;
import org.obiba.git.command.TagDeleteCommand;
import org.obiba.magma.MagmaEngine;
import org.obiba.magma.ValueView;
import org.obiba.magma.views.View;
import org.obiba.magma.views.ViewPersistenceStrategy;
import org.obiba.magma.views.support.VariableOperationContext;
import org.obiba.magma.xstream.MagmaXStreamExtension;
import org.obiba.opal.core.vcs.OpalGitUtils;
import org.obiba.opal.core.vcs.command.OpalWriteViewsCommand;
import org.obiba.opal.spi.r.datasource.magma.ResourceView;
import org.obiba.opal.spi.resource.TabularResourceConnectorFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import jakarta.annotation.Nullable;
import jakarta.validation.constraints.NotNull;
import java.io.*;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Component
public class OpalViewPersistenceStrategy implements ViewPersistenceStrategy {

  private static final Logger log = LoggerFactory.getLogger(OpalViewPersistenceStrategy.class);

  private GitCommandHandler gitCommandHandler;

  private TabularResourceConnectorFactory tabularResourceConnectorFactory;

  // ponytail: one thread, a slow resource delays the other resource views (not the tables); a pool if that matters
  private final ExecutorService resourceViewInitialiser = Executors.newSingleThreadExecutor(runnable -> {
    Thread thread = new Thread(runnable, "Resource View Initialiser");
    thread.setDaemon(true);
    return thread;
  });

  @Autowired
  public void setGitCommandHandler(GitCommandHandler gitCommandHandler) {
    this.gitCommandHandler = gitCommandHandler;
  }

  @Autowired
  public void setTabularResourceConnectorFactory(TabularResourceConnectorFactory tabularResourceConnectorFactory) {
    this.tabularResourceConnectorFactory = tabularResourceConnectorFactory;
  }

  @Override
  public void writeViews(@NotNull String datasourceName, @NotNull Set<ValueView> views, @Nullable String comment,
                         @Nullable VariableOperationContext context) {
    log.debug("WriteViews ds: {} views: {}", datasourceName, views.size());
    OpalWriteViewsCommand.Builder builder = new OpalWriteViewsCommand.Builder(
        OpalGitUtils.getGitViewsRepoFolder(datasourceName), views, comment, context);

    gitCommandHandler.execute(builder.build());
  }

  @Override
  public void writeView(@NotNull String datasourceName, @NotNull ValueView view, @Nullable String comment,
                        @Nullable VariableOperationContext context) {
    writeViews(datasourceName, ImmutableSet.of(view), comment, context);
  }

  @Override
  public void removeView(@NotNull String datasourceName, @NotNull String viewName) {
    log.debug("RemoveView ds: {}, view: {}", datasourceName, viewName);
    // first the files: if this fails the view is rolled back and must keep its tags
    gitCommandHandler.execute(new DeleteFilesCommand.Builder(OpalGitUtils.getGitViewsRepoFolder(datasourceName),
        OpalGitUtils.getGitViewsWorkFolder(), viewName, "Remove " + viewName).build());
    // the commits of the tags are not reachable by the name of a renamed view, and a new view can reuse this name
    try {
      gitCommandHandler.execute(new TagDeleteCommand.Builder(OpalGitUtils.getGitViewsRepoFolder(datasourceName),
          OpalGitUtils.getGitViewsWorkFolder(), OpalGitUtils.getViewTagsPrefix(viewName)).build());
    } catch (RuntimeException e) {
      // the view is gone from git: failing here would roll it back in memory only
      log.warn("Failed deleting the tags of the removed view {} in datasource {}", viewName, datasourceName, e);
    }
  }

  @Override
  public void removeViews(String datasourceName) {
    log.debug("RemoveViews ds: {}", datasourceName);
    try {
      FileUtil.delete(OpalGitUtils.getGitViewsRepoFolder(datasourceName));
      FileUtil.delete(new File(OpalGitUtils.getGitViewsWorkFolder(), datasourceName));
    } catch (IOException e) {
      throw new RuntimeException("Failed deleting views in git for datasource: " + datasourceName, e);
    }

  }

  @Override
  public Set<ValueView> readViews(@NotNull String datasourceName) {
    log.debug("ReadViews ds: {}", datasourceName);
    File datasourceRepo = OpalGitUtils.getGitViewsRepoFolder(datasourceName);
    ImmutableSet.Builder<ValueView> builder = ImmutableSet.builder();
    List<String> viewNames = Lists.newArrayList();
    if (datasourceRepo.exists()) {
      // the deferred initialisations run as the reader of the views, not as whoever first touches a view
      Subject subject = SecurityUtils.getSubject();
      for (ValueView view : readGitViews(datasourceRepo)) {
        setConnector(view);
        if (view instanceof ResourceView resView) {
          // evaluating a resource can be slow: the datasource being loaded, and the next ones, do not wait for it
          resView.initialiseWith(task -> resourceViewInitialiser.execute(subject.associateWith(task)));
        }
        builder.add(view);
        viewNames.add(view.getName());
      }
    }
    readLegacyViews(datasourceName, builder, viewNames);
    return builder.build();
  }

  /**
   * Read the view from its View.xml file at the commit. The view is not initialised.
   */
  public ValueView readView(@NotNull String datasourceName, @NotNull String viewName, @NotNull String commitId) {
    String xml = gitCommandHandler.execute(new FetchBlobCommand.Builder(OpalGitUtils.getGitViewsRepoFolder(datasourceName),
        OpalGitUtils.getGitViewsWorkFolder(), OpalGitUtils.getViewFilePath(viewName)).commitId(commitId).build());
    ValueView view = (ValueView) getXStream().fromXML(xml);
    setConnector(view);
    return view;
  }

  private void setConnector(ValueView view) {
    if (view instanceof ResourceView resView) {
      resView.setConnector(tabularResourceConnectorFactory.newConnector(resView.getProject(), resView.getResource(), resView.getProfile()));
    }
  }

  private void readLegacyViews(String datasourceName, ImmutableSet.Builder<ValueView> builder, List<String> viewNames) {
    LegacyViews legacyViews = new LegacyViews(datasourceName);
    boolean noLegacy = true;
    for (View view : legacyViews.readViews()) {
      if (!viewNames.contains(view.getName())) {
        builder.add(view);
        noLegacy = false;
      }
    }
    if (noLegacy) {
      legacyViews.removeViews();
    }
  }

  /**
   * Runs the task once the resource view initialisations queued so far are done.
   */
  public void executeAfterResourceViews(Runnable task) {
    resourceViewInitialiser.execute(task);
  }

  @Override
  public void dispose() {
    resourceViewInitialiser.shutdownNow();
  }

  @Override
  public void initialise() {

  }

  private Set<ValueView> readGitViews(File datasourceRepo) {
    Set<InputStream> files = gitCommandHandler
        .execute(new ReadFilesCommand.Builder(datasourceRepo, OpalGitUtils.getGitViewsWorkFolder()).recursive(true).filter("View\\.xml$").build());

    return files.stream()
        .map(file -> {
          InputStreamReader reader = new InputStreamReader(file, Charsets.UTF_8);
          ValueView view = (ValueView) getXStream().fromXML(reader);
          // TODO inject connector
          return view;
        }).collect(Collectors.toSet());
  }

  private XStream getXStream() {
    return MagmaEngine.get().getExtension(MagmaXStreamExtension.class).getXStreamFactory().createXStream();
  }

  /**
   * Used to read views from previous Opal versions (<= 1.15)
   */
  private final class LegacyViews {
    private static final String CONF_DIRECTORY_NAME = "conf";

    private static final String VIEWS_DIRECTORY_NAME = "views";

    private final File viewsDirectory;

    @NotNull
    private final String datasourceName;

    LegacyViews(@NotNull String datasourceName) {
      String viewsDirectoryName = System.getProperty("OPAL_HOME") + File.separator //
          + CONF_DIRECTORY_NAME + File.separator + VIEWS_DIRECTORY_NAME;
      viewsDirectory = new File(viewsDirectoryName);
      this.datasourceName = datasourceName;
    }

    @SuppressWarnings("unchecked")
    @NotNull
    public Set<View> readViews() {
      Set<View> result = ImmutableSet.of();
      File datasourceViewsFile = getDatasourceViewsFile();
      if (!datasourceViewsFile.exists()) {
        return result;
      }
      log.debug("Reading the legacy views '{}'.", datasourceViewsFile.getAbsolutePath());
      InputStreamReader reader = null;
      try {
        reader = new InputStreamReader(new FileInputStream(datasourceViewsFile), Charsets.UTF_8);
        result = (Set<View>) getXStream().fromXML(reader);
      } catch (FileNotFoundException e) {
        return ImmutableSet.of();
      } finally {
        StreamUtil.silentSafeClose(reader);
      }
      return result;
    }

    private void removeViews() {
      File datasourceViewsFile = getDatasourceViewsFile();
      if (datasourceViewsFile.exists()) {
        datasourceViewsFile.delete();
      }
    }

    private String normalizeDatasourceName() {
      return Pattern.compile("([^a-zA-Z0-9-_. ])").matcher(datasourceName).replaceAll("");
    }

    private File getDatasourceViewsFile() {
      return new File(viewsDirectory, normalizeDatasourceName() + ".xml");
    }
  }

}
