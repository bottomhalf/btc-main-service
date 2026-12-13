package bt.conference.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
@JsonIgnoreProperties(ignoreUnknown = true)
public class KafkaEmailEvent {

    private String FierhubToken;

    private String From;

    private String Body;

    private String Title;

    private String Subject;

    @Builder.Default
    private List<String> CC = new ArrayList<>();

    @Builder.Default
    private List<String> BCC = new ArrayList<>();

    private List<String> To;

    @Builder.Default
    private List<AttachmentDetail> Attachments = new ArrayList<>();
}