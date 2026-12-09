/*
 * Copyright (c) 2026 OBiBa. All rights reserved.
 *
 * This program and the accompanying materials
 * are made available under the terms of the GNU Public License v3.0.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package org.obiba.opal.web.ws.provider;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import jakarta.ws.rs.core.MediaType;

import org.junit.Test;
import org.obiba.opal.web.model.Projects.ResourceReferenceDto;
import org.obiba.opal.web.support.InvalidRequestException;

import static org.fest.assertions.api.Assertions.assertThat;
import static org.junit.Assert.fail;

public class ProtobufJsonReaderProviderTest {

  @Test
  public void test_missingRequiredFieldsIsInvalidRequest() throws IOException {
    try {
      read("{\"name\": \"r\", \"project\": \"p\"}");
      fail("expected InvalidRequestException");
    } catch(InvalidRequestException e) {
      assertThat(e.getMessage()).isEqualTo("InvalidRequestBody");
      assertThat(e.getMessageArgs().get(0)).contains("provider, factory, parameters");
    }
  }

  @Test(expected = InvalidRequestException.class)
  public void test_malformedJsonIsInvalidRequest() throws IOException {
    read("{\"name\": ");
  }

  @Test(expected = InvalidRequestException.class)
  public void test_badUnicodeEscapeIsInvalidRequest() throws IOException {
    read("{\"name\": \"\\uZZZZ\"}");
  }

  @SuppressWarnings({ "unchecked", "rawtypes" })
  private Object read(String json) throws IOException {
    return new ProtobufJsonReaderProvider().readFrom((Class) ResourceReferenceDto.class, ResourceReferenceDto.class,
        null, MediaType.APPLICATION_JSON_TYPE, null,
        new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)));
  }
}
