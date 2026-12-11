package bt.conference.entity;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Transient;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;
import org.springframework.data.mongodb.core.mapping.MongoId;
import org.springframework.data.mongodb.core.mapping.FieldType;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import com.fasterxml.jackson.annotation.JsonProperty;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
@Document(collection = "conversations")
@JsonIgnoreProperties(ignoreUnknown = true)
public class Conversation {

    @Id
    @MongoId(FieldType.STRING)
    private String id;

    @Field("avatar")
    private String avatar;

    @Field("createdAt")
    private Instant createdAt;

    @Field("createdBy")
    private String createdBy;

    @Field("description")
    private String description;

    @Field("isDeleted")
    private boolean isDeleted;

    @Field("lastMessageAt")
    private Instant lastMessageAt;

    @Field("lastMessageId")
    private String lastMessageId;

    @Field("memberCount")
    private int memberCount;

    @Field("settings")
    private ConversationSettings settings;

    @Field("title")
    private String title;

    @Field("type")
    private String type;

    @Field("searchableMemberInfo")
    private List<String> searchableMemberInfo;

    @Field("participantIds")
    private List<String> participantIds;

    // Transient fields for API payloads/compatibility

    @Transient
    private List<Participant> participants;

    @JsonProperty("conversation_id")
    public String getConversationId() {
        return id;
    }

    @JsonProperty("last_message_at")
    public Long getLastMessageAtMillis() {
        return lastMessageAt != null ? lastMessageAt.toEpochMilli() : null;
    }

    @JsonProperty("member_count")
    public int getMemberCountSnakeCase() {
        return memberCount;
    }

    @JsonProperty("members")
    public List<Participant> getMembers() {
        return participants != null ? participants : Collections.emptyList();
    }

    @Data
    @Builder
    @AllArgsConstructor
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Participant {
        @Field("userId")
        private String userId;

        @Field("firstName")
        private String firstName;

        @Field("lastName")
        private String lastName;

        @Field("email")
        private String email;

        @Field("avatar")
        private String avatar;

        @Field("joinedAt")
        private Instant joinedAt;

        @Field("role")
        private String role;

        @Field("status")
        private String status;

        @JsonProperty("user_id")
        public String getUserIdSnake() { return userId; }

        @JsonProperty("first_name")
        public String getFirstNameSnake() { return firstName; }

        @JsonProperty("last_name")
        public String getLastNameSnake() { return lastName; }

        @JsonProperty("joined_at")
        public Long getJoinedAtMillis() { return joinedAt != null ? joinedAt.toEpochMilli() : null; }
    }

    @Data
    @Builder
    @AllArgsConstructor
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class LastMessage {
        @Field("messageId")
        private String messageId;

        @Field("content")
        private String content;

        @Field("senderId")
        private String senderId;

        @Field("senderName")
        private String senderName;

        @Field("sentAt")
        private Instant sentAt;
    }

    @Data
    @Builder
    @AllArgsConstructor
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class ConversationSettings {
        @Field("allowReactions")
        private boolean allowReactions;

        @Field("allowPinning")
        private boolean allowPinning;

        @Field("adminOnlyPost")
        private boolean adminOnlyPost;
    }
}