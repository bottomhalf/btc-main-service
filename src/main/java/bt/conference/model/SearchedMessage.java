package bt.conference.model;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class SearchedMessage {
    MessageSearchResult searchResult;
    Map<String, Object> userStatus;
    @JsonProperty("isNewConversation")
    boolean isNewConversation;
    String newConversationId;
}
