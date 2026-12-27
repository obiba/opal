/*
 * Copyright (c) 2021 OBiBa. All rights reserved.
 *
 * This program and the accompanying materials
 * are made available under the terms of the GNU Public License v3.0.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package org.obiba.opal.web.shell;

import com.google.common.base.Strings;
import com.google.common.collect.Lists;
import jakarta.annotation.Nullable;
import jakarta.ws.rs.ForbiddenException;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriBuilder;
import org.apache.commons.vfs2.FileSystemException;
import org.apache.shiro.SecurityUtils;
import org.obiba.magma.Datasource;
import org.obiba.magma.MagmaEngine;
import org.obiba.magma.NoSuchDatasourceException;
import org.obiba.magma.security.SecuredDatasource;
import org.obiba.magma.support.MagmaEngineReferenceResolver;
import org.obiba.magma.support.MagmaEngineTableResolver;
import org.obiba.opal.core.service.ProjectsState;
import org.obiba.opal.core.service.ProjectsState.State;
import org.obiba.opal.shell.CommandJob;
import org.obiba.opal.shell.CommandRegistry;
import org.obiba.opal.shell.Dtos;
import org.obiba.opal.shell.commands.Command;
import org.obiba.opal.web.support.InvalidRequestException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public abstract class AbstractProjectCommandsResource extends AbstractCommandsResource {

  private static final Logger log = LoggerFactory.getLogger(AbstractProjectCommandsResource.class);

  protected CommandRegistry commandRegistry;

  protected ProjectsState projectsState;

  @Autowired
  @Qualifier("web")
  public void setCommandRegistry(CommandRegistry commandRegistry) {
    this.commandRegistry = commandRegistry;
  }

  @Autowired
  public void setProjectsState(ProjectsState projectsState) {
    this.projectsState = projectsState;
  }

  protected abstract String getName();

  @Override
  protected CommandJob newCommandJob(String jobName, Command<?> command) {
    CommandJob job = super.newCommandJob(jobName, command);
    job.setProject(getName());
    return job;
  }

  protected Datasource getDatasourceOrTransientDatasource(String datasourceName) throws NoSuchDatasourceException {
    return MagmaEngine.get().hasDatasource(datasourceName)
        ? MagmaEngine.get().getDatasource(datasourceName)
        : MagmaEngine.get().getTransientDatasourceInstance(datasourceName);
  }

  protected boolean checkCommandIsBlocked(String projectName, boolean forProjectRefresh) {
    String projectState = projectsState.getProjectState(projectName);

    if (forProjectRefresh) {
      // a project in error can be reloaded, e.g. once its database is reachable
      return !State.READY.name().equals(projectState) && !State.ERRORS.name().equals(projectState);
    } else {
      return State.LOADING.name().equals(projectState);
    }
  }

  /**
   * Full names of the tables to read: the given ones and the ones of the source project, all with the permission on
   * values. The command must be given this list instead of the source, so that it does not process a table that would
   * have appeared in the source after the check.
   */
  protected List<String> resolveReadableTables(@Nullable String source, List<String> tables) {
    Set<String> names = new LinkedHashSet<>(tables);
    if (!Strings.isNullOrEmpty(source)) {
      if (!MagmaEngine.get().hasDatasource(source) && MagmaEngine.get().hasTransientDatasource(source)) {
        // the command cannot resolve the tables of a transient datasource by their names
        throw new InvalidRequestException("TransientSourceNotSupported", source);
      }
      MagmaEngine.get().getDatasource(source).getValueTables().forEach(table -> names.add(source + "." + table.getName()));
    }
    names.forEach(this::ensureTableValuesAccess);
    return Lists.newArrayList(names);
  }

  /**
   * Check that the tables can be written in the destination project, under the name that the copy command will give them.
   */
  protected void ensureDestinationWriteAccess(String destination, @Nullable String destinationTableName, List<String> tables) {
    ensureDatasourceWriteAccess(destination);
    // the copy command ignores the new name when there are several tables
    ensureTableWriteAccess(destination, destinationTableName != null && tables.size() == 1
        ? List.of(destinationTableName)
        : tables.stream().map(table -> MagmaEngineTableResolver.valueOf(table).getTableName()).toList());
  }

  protected void ensureTableValuesAccess(String table) {
    MagmaEngineReferenceResolver resolver = MagmaEngineTableResolver.valueOf(table);
    if(!SecurityUtils.getSubject().isPermitted("rest:/datasource/" + resolver.getDatasourceName() + "/table/" +
        resolver.getTableName() + "/valueSet:GET:GET/GET")) {
      throw new InvalidRequestException("AccessDeniedToTableValues", table);
    }
  }

  protected void ensureTableWriteAccess(String datasource, List<String> tables) {
    Datasource ds = MagmaEngine.get().getDatasource(datasource);
    if(ds instanceof SecuredDatasource) {
      // by-pass security otherwise existing but not visible table could confuse
      ds = ((SecuredDatasource) ds).getWrappedDatasource();
    }
    for (String table : tables) {
      if (ds.hasValueTable(table)) {
        // if table exists, check for higher level of permission on table
        if (!SecurityUtils.getSubject().isPermitted("rest:/datasource/" + datasource + "/table/" + table + ":DELETE")) {
          throw new InvalidRequestException("TableWriteNotAuthorized", datasource, table);
        }
      } else {
        // make sure it can be created
        ensureDatasourceWriteAccess(datasource);
      }
    }
  }

  protected void ensureDatasourceWriteAccess(String datasource) {
    if(!SecurityUtils.getSubject().isPermitted("rest:/project/" + datasource + "/commands/_import:POST")) {
      throw new InvalidRequestException("DataWriteNotAuthorized", datasource);
    }
  }

  protected void ensureFileWriteAccess(String path) {
    if(!SecurityUtils.getSubject().isPermitted("rest:/files" + resolvePath(path) + ":POST")) {
      throw new InvalidRequestException("FileWriteNotAuthorized", path);
    }
  }

  protected void ensureFileReadAccess(String path) {
    if(!SecurityUtils.getSubject().isPermitted("rest:/files" + resolvePath(path) + ":GET")) {
      throw new InvalidRequestException("FileReadNotAuthorized", path);
    }
  }

  /**
   * The path of the file that the command will use, i.e. with its relative and encoded parts resolved.
   */
  private String resolvePath(String path) {
    try {
      return opalFileSystemService.getFileSystem().getRoot().resolveFile(path).getName().getPath();
    } catch(FileSystemException e) {
      throw new InvalidRequestException("InvalidFilePath", path);
    }
  }

  /**
   * For the commands that process everything in the project, its resources and permissions included.
   */
  protected void ensureProjectAdministration() {
    if(!SecurityUtils.getSubject().isPermitted("rest:/project/" + getName() + ":POST")) {
      throw new ForbiddenException();
    }
  }

  @Override
  protected Response buildLaunchCommandResponse(CommandJob commandJob) {
    return Response.created(
        UriBuilder.fromPath("/").path(WebShellResource.class).path(WebShellResource.class, "getCommand").build(commandJob.getId()))
        .entity(Dtos.asDto(commandJob))
        .build();
  }
}
