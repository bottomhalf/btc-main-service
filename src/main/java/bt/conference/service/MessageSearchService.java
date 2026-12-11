package bt.conference.service;

import bt.conference.entity.Conversation;
import bt.conference.model.MessageSearchResult;
import bt.conference.model.SearchedMessage;
import bt.conference.repository.ConversationRepository;
import bt.conference.repository.MessageSearchRepository;
import bt.conference.repository.MessageSearchRepository.MessageSearchCriteria;
import bt.conference.repository.UserPresenceRedisRepository;
import com.fierhub.model.UserSession;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
@RequiredArgsConstructor
public class MessageSearchService {

    private final MessageSearchRepository messageRepository;
    private final UserPresenceRedisRepository presenceRepository;
    private final ConversationRepository conversationRepository;
    private final UtilService utilService;
    private final UserSession userSession;

    /**
     * Search a message
     */
    public SearchedMessage searchMessagesService(String conId, String recipientId, int page, int limit) {
        boolean isNewIdGenerated = false;
        if (page <= 0) {
            page = 1;
        }

        if (limit <= 0) {
            limit = 20;
        }

        if ((conId == null || conId.isEmpty()) && !recipientId.isEmpty()) {
            conId = utilService.generateMongoObjectId(
                    userSession.getUserId(),
                    recipientId
            );

            isNewIdGenerated = true;
        }

        MessageSearchCriteria criteria = MessageSearchCriteria.builder()
                .conversationId(conId)
                .skip((page - 1) * limit)
                .limit(limit)
                .build();

        MessageSearchResult searchResult = this.messageRepository.searchMessages(criteria);

        assert conId != null;
        Conversation conversation = conversationRepository.findById(conId).orElse(null);

        Set<String> userIdsToFetch = new HashSet<>();

        if (conversation != null && conversation.getParticipantIds() != null) {
            var teamMembersId = conversation.getParticipantIds()
                    .stream()
                    .filter(x -> !x.equals(conversation.getCreatedBy()))
                    .limit(10)
                    .toList();
            userIdsToFetch.addAll(teamMembersId);
        }

        Map<String, Object> userStatuses = new HashMap<>();
        if (!userIdsToFetch.isEmpty()) {
            userStatuses = presenceRepository.getPresenceForUsers(userIdsToFetch);
        }

        return SearchedMessage
                .builder()
                .searchResult(searchResult)
                .userStatus(userStatuses)
                .isNewConversation(isNewIdGenerated)
                .newConversationId(conId)
                .build();
    }
}
