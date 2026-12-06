package com.vkarun.foodcircle.assistant;

import com.vkarun.foodcircle.dto.AssistantResponse;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// Which path the assistant takes, with all three steps as Mockito fakes (no model, no database).
class AssistantServiceTest {

    private static final String QUESTION = "Is Paradise's biryani good?";

    private final IntentParser intentParser = mock(IntentParser.class);
    private final PlaceFactsService placeFactsService = mock(PlaceFactsService.class);
    private final PlaceAnswerWriter placeAnswerWriter = mock(PlaceAnswerWriter.class);
    private final AssistantService service = new AssistantService(intentParser, placeFactsService, placeAnswerWriter);

    private static final AssistantIntent PLACE_INTENT =
            new AssistantIntent(AssistantIntent.Type.PLACE, "Paradise", null, null, "biryani",
                    AssistantIntent.Aspect.FOOD);

    private static final PlaceFacts FACTS = new PlaceFacts("Paradise", "biryani", PlaceFacts.TopicResult.AT_NEAREST,
            new PlaceFacts.Chain(1, 4.5, 1),
            new PlaceFacts.Branch("Paradise", null, 1.1, 4.5, 5.0, 1, true, 1, List.of(),
                    List.of(new PlaceFacts.TopicReview(4.5, "great biryani"))),
            null, "straight-line distance");

    @Test
    void placeQuestion_buildsTheFacts_andCall2WritesTheAnswer() {
        when(intentParser.understand(QUESTION)).thenReturn(PLACE_INTENT);
        when(placeFactsService.build("Paradise", "biryani", 17.44, 78.39)).thenReturn(Optional.of(FACTS));
        when(placeAnswerWriter.write(FACTS)).thenReturn("The biryani is liked.");

        AssistantResponse response = service.ask(QUESTION, 17.44, 78.39);

        assertThat(response.answer()).isEqualTo("The biryani is liked.");
        assertThat(response.intent()).isEqualTo(PLACE_INTENT);
        assertThat(response.facts()).isEqualTo(FACTS);
    }

    @Test
    void unknownPlace_givesTheFixedNotFoundReply_withoutCall2() {
        when(intentParser.understand(QUESTION)).thenReturn(PLACE_INTENT);
        when(placeFactsService.build(anyString(), anyString(), anyDouble(), anyDouble())).thenReturn(Optional.empty());

        AssistantResponse response = service.ask(QUESTION, 17.44, 78.39);

        assertThat(response.answer()).isEqualTo("I couldn't find a place called \"Paradise\" in Hyderabad.");
        assertThat(response.facts()).isNull();
        verify(placeAnswerWriter, never()).write(any());
    }

    @Test
    void nearbyQuestion_getsTheFixedNotReadyReply_withoutFactsOrCall2() {
        AssistantIntent nearby = new AssistantIntent(AssistantIntent.Type.NEARBY, null, 4.0, null, "coffee",
                AssistantIntent.Aspect.FOOD);
        when(intentParser.understand("good coffee near me")).thenReturn(nearby);

        AssistantResponse response = service.ask("good coffee near me", 17.44, 78.39);

        assertThat(response.answer()).isEqualTo(AssistantService.NEARBY_NOT_READY);
        assertThat(response.intent()).isEqualTo(nearby);
        verify(placeFactsService, never()).build(anyString(), anyString(), anyDouble(), anyDouble());
        verify(placeAnswerWriter, never()).write(any());
    }
}
