package bt.conference.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "organization_meeting_policies", schema = "public")
public class OrganizationMeetingPolicy {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "\"policyId\"")
    private Long policyId;

    @Column(name = "\"organizationId\"", nullable = false, unique = true)
    private Long organizationId;

    @Column(name = "\"allowExternalParticipants\"", nullable = false)
    private Boolean allowExternalParticipants;

    @Column(name = "\"allowGuestAccess\"", nullable = false)
    private Boolean allowGuestAccess;

    @Column(name = "\"requireAuthentication\"", nullable = false)
    private Boolean requireAuthentication;

    @Column(name = "\"waitingRoomEnabled\"", nullable = false)
    private Boolean waitingRoomEnabled;

    @Column(name = "\"recordingAllowed\"", nullable = false)
    private Boolean recordingAllowed;

    @Column(name = "\"recordingRequiresAdmin\"", nullable = false)
    private Boolean recordingRequiresAdmin;

    @Column(name = "\"screenSharingAllowed\"", nullable = false)
    private Boolean screenSharingAllowed;

    @Column(name = "\"chatEnabled\"", nullable = false)
    private Boolean chatEnabled;

    @Column(name = "\"privateChatEnabled\"", nullable = false)
    private Boolean privateChatEnabled;

    @Column(name = "\"allowParticipantUnmute\"", nullable = false)
    private Boolean allowParticipantUnmute;

    @Column(name = "\"allowParticipantVideo\"", nullable = false)
    private Boolean allowParticipantVideo;

    @Column(name = "\"allowMeetingTranscription\"", nullable = false)
    private Boolean allowMeetingTranscription;

    @Column(name = "\"maxParticipants\"", nullable = false)
    private Integer maxParticipants;

    @Column(name = "\"maxMeetingDurationMinutes\"", nullable = false)
    private Integer maxMeetingDurationMinutes;

    @Column(name = "\"maxConcurrentMeetings\"", nullable = false)
    private Integer maxConcurrentMeetings;

    @Column(name = "\"defaultRecordingRetentionDays\"", nullable = false)
    private Integer defaultRecordingRetentionDays;

    @Column(name = "\"defaultMeetingVisibility\"", nullable = false, length = 30)
    private String defaultMeetingVisibility;

    @Column(name = "\"updatedAt\"", nullable = false)
    private OffsetDateTime updatedAt;
}
