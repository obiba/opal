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
import java.lang.annotation.Annotation;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Collection;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.ext.MessageBodyReader;
import jakarta.ws.rs.ext.Provider;

import org.obiba.opal.web.support.InvalidRequestException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.google.protobuf.CodedInputStream;
import com.google.protobuf.ExtensionRegistry;
import com.google.protobuf.Message;
import com.google.protobuf.InvalidProtocolBufferException;
import com.google.protobuf.Message.Builder;
import com.google.protobuf.UninitializedMessageException;

@Component
@Provider
@Consumes("application/x-protobuf")
public class ProtobufNativeReaderProvider extends AbstractProtobufProvider implements MessageBodyReader<Object> {

  private final int messageSizeLimit;

  @Autowired
  public ProtobufNativeReaderProvider(@Value("${org.obiba.opal.ws.messageSizeLimit}") int messageSizeLimit) {
    this.messageSizeLimit = messageSizeLimit;
  }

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
    try {
      return read(builder, extensionRegistry, entityStream, isWrapped(type, genericType, annotations, mediaType));
    } catch(UninitializedMessageException | InvalidProtocolBufferException e) {
      throw new InvalidRequestException("InvalidRequestBody", e.getMessage());
    }
  }

  private Object read(Builder builder, ExtensionRegistry extensionRegistry, InputStream entityStream, boolean wrapped)
      throws IOException {
    if(wrapped) {
      Collection<Message> msgs = new ArrayList<>();
      Builder b = builder.clone();
      while(b.mergeDelimitedFrom(entityStream, extensionRegistry)) {
        msgs.add(b.build());
        b = builder.clone();
      }
      return msgs;
    }
    CodedInputStream cis = CodedInputStream.newInstance(entityStream);
    cis.setSizeLimit(messageSizeLimit);
    return builder.mergeFrom(cis, extensionRegistry).build();
  }
}
