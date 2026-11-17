package ua.nure.leaktrack;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import ua.nure.leaktrack.dto.CreateUserRequest;
import ua.nure.leaktrack.dto.LoginRequest;
import ua.nure.leaktrack.exception.ApiException;
import ua.nure.leaktrack.persistence.entity.UserRole;
import ua.nure.leaktrack.service.InputRules;

import static org.assertj.core.api.Assertions.*;

class InputRulesTests {
    @Test
    void passwordLimitsUseUtf8BytesAndDoNotTrim() {
        assertThatCode(() -> InputRules.password(" valid synthetic password ")).doesNotThrowAnyException();
        assertThatThrownBy(() -> InputRules.password("я".repeat(37))).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> InputRules.password("short")).isInstanceOf(ApiException.class);
    }

    @Test
    void passwordDtosDoNotExposeCredentialsInLogsOrJson() {
        String password = "Synthetic-only-password";
        var request = new CreateUserRequest("Synthetic", "test@example.invalid", password, null, UserRole.RESIDENT);
        var json = JsonMapper.builder().build();
        assertThat(request.toString()).doesNotContain(password);
        assertThat(new LoginRequest("test@example.invalid", password).toString()).doesNotContain(password);
        assertThat(json.writeValueAsString(request)).doesNotContain(password, "\"password\"");
    }

    @Test
    void metadataShapeAndSizeAreBounded() {
        var json = JsonMapper.builder().build();
        assertThatCode(() -> InputRules.json(json.readTree("[{\"name\":\"synthetic\"}]"), true)).doesNotThrowAnyException();
        assertThatThrownBy(() -> InputRules.json(json.readTree("[]"), false)).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> InputRules.json(json.valueToTree(java.util.Map.of("data", "x".repeat(8192))), false))
                .isInstanceOf(ApiException.class);
    }
}