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

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.core.Response;
import org.obiba.opal.core.domain.database.Database;
import org.obiba.opal.core.runtime.OpalRuntime;
import org.obiba.opal.core.service.database.DatabaseRegistry;
import org.obiba.opal.shell.commands.Command;
import org.obiba.opal.shell.commands.options.CopyCommandOptions;
import org.obiba.opal.shell.web.ExportCommandOptionsDtoImpl;
import org.obiba.opal.web.model.Commands;
import org.obiba.opal.web.support.ConflictingRequestException;
import org.obiba.opal.web.support.InvalidRequestException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@Scope("request")
@Path("/project/{name}/commands/_export")
@Tag(name = "Projects", description = "Operations on projects")
@Tag(name = "Tasks", description = "Operations on tasks")
public class ProjectCommandsExportResource extends AbstractProjectCommandsResource {

  private static final Logger log = LoggerFactory.getLogger(ProjectCommandsExportResource.class);

  @PathParam("name")
  protected String name;

  private DatabaseRegistry databaseRegistry;

  private OpalRuntime opalRuntime;

  @Autowired
  public void setDatabaseRegistry(DatabaseRegistry databaseRegistry) {
    this.databaseRegistry = databaseRegistry;
  }

  @Autowired
  public void setOpalRuntime(OpalRuntime opalRuntime) {
    this.opalRuntime = opalRuntime;
  }

  @Override
  public String getName() {
    return name;
  }

  @POST
  @Operation(
    summary = "Export project data",
    description = "Exports data tables from the project to various formats (CSV, JSON, Excel, etc.) or destinations."
  )
  @ApiResponses({
    @ApiResponse(responseCode = "201", description = "Export command successfully launched"),
    @ApiResponse(responseCode = "409", description = "Project is momentarily not reloadable"),
    @ApiResponse(responseCode = "403", description = "Insufficient permissions to access tables or write to destination"),
    @ApiResponse(responseCode = "500", description = "Internal server error")
  })
  public Response exportData(Commands.ExportCommandOptionsDto options) {
    if (checkCommandIsBlocked(name, false)) throw new ConflictingRequestException("ProjectMomentarilyNotReloadable", name);

    // before the command options are built, as this may create the output folder
    if (options.hasDestination() && options.hasOut()) throw new InvalidRequestException("DestinationAndOutAreExclusive");

    String commandName = "export";

    List<String> tables = resolveReadableTables(options.hasSource() ? options.getSource() : null, options.getTablesList());

    if(options.hasDestination()) {
      ensureDestinationWriteAccess(options.getDestination(),
          options.hasDestinationTableName() ? options.getDestinationTableName() : null, tables);
    } else if(options.hasOut()) {
      ensureOutWriteAccess(options.getFormat(), options.getOut());
    }

    CopyCommandOptions copyOptions = new ExportCommandOptionsDtoImpl(opalFileSystemService,
        options.toBuilder().clearSource().clearTables().addAllTables(tables).build());
    Command<CopyCommandOptions> copyCommand = commandRegistry.newCommand(commandName);
    copyCommand.setOptions(copyOptions);

    return launchCommand(commandName, copyCommand);
  }

  /**
   * The output is a database name, the parameters of a datasource plugin or a file path, depending on the format.
   */
  private void ensureOutWriteAccess(String format, String out) {
    if (format.equalsIgnoreCase("jdbc")) {
      // identifiers database is not listed
      for (Database database : databaseRegistry.list(Database.Usage.EXPORT)) {
        if (database.getName().equals(out)) return;
      }
      throw new InvalidRequestException("DatabaseExportNotAuthorized", out);
    }
    // a datasource plugin checks the files when resolving the paths found in its parameters
    if (!opalRuntime.hasServicePlugin(format)) ensureFileWriteAccess(out);
  }

}
