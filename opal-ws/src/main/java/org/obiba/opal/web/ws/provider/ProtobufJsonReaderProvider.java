/*
 * Copyright (c) 2021 OBiBa. All rights reserved.
 *
 * This program and the accompanying materials
 * are made available under the terms of the GNU Public License v3.0.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package org.obiba.opal.web.ws.provider;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.annotation.Annotation;
import java.lang.reflect.Type;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.ext.MessageBodyReader;
import jakarta.ws.rs.ext.Provider;

import org.obiba.opal.web.support.InvalidRequestException;
import org.obiba.opal.web.ws.util.JsonIoUtil;
import org.springframework.stereotype.Component;

import com.google.protobuf.ExtensionRegistry;
import com.google.protobuf.Message;
import com.google.protobuf.Message.Builder;
import com.google.protobuf.UninitializedMessageException;
import com.googlecode.protobuf.format.JsonFormat;

@Component
@Provider
@Consumes({ "application/x-protobuf+json", "application/json" })
public class ProtobufJsonReaderProvider extends AbstractProtobufProvider implements MessageBodyReader<Object> {

  @Override
  public boolean isReadable(Class<?> type, Type genericType, Annotation[] annotations, MediaType mediaType) {
    return Message.class.isAssignableFrom(type) || isWrapped(type, genericType, annotations, mediaType);
  }

  @Override
  public Object readFrom(Class<Object> type, Type genericType, Annotation[] annotations, MediaType mediaType,
      MultivaluedMap<String, String> httpHeaders, InputStream entityStream)
      throws IOException, WebApplicationException {
    Class<Message> messageType = extractMessageType(type, genericType, annotations, mediaType);

    ExtensionRegistry extensionRegistry = protobuf().extensions().forMessage(messageType);
    Builder builder = protobuf().builders().forMessage(messageType);

    Readable input = new InputStreamReader(entityStream, "UTF-8");
    try {
      if(isWrapped(type, genericType, annotations, mediaType)) {
        // JsonFormat does not provide a mergeCollection method
        return JsonIoUtil.mergeCollection(input, extensionRegistry, builder);
      }
      JsonFormat.merge(input, extensionRegistry, builder);
      return builder.build();
    } catch(UninitializedMessageException | JsonFormat.ParseException | IllegalArgumentException e) {
      // IllegalArgumentException: the tokenizer throws NumberFormatException on a malformed unicode escape
      throw new InvalidRequestException("InvalidRequestBody", e.getMessage());
    }
  }
}
