package ua.nure.leaktrack.exception;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import java.util.List;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
public class ProblemResponses {
    private final JsonMapper json = JsonMapper.builder().build();

    public ProblemDetail create(HttpStatus status, String code, String path, Locale locale) {
        boolean ukrainian = "uk".equals(locale.getLanguage());
        String detail = switch (status.value()) {
            case 400 -> ukrainian ? "Перевірте поля запиту." : "Check the request fields.";
            case 401 -> ukrainian ? "Потрібна автентифікація." : "Authentication is required or credentials are invalid.";
            case 403 -> ukrainian ? "Доступ заборонено." : "This operation is not permitted.";
            case 404 -> ukrainian ? "Ресурс не знайдено." : "The resource was not found.";
            case 409 -> ukrainian ? "Операція суперечить поточному стану ресурсу." : "The operation conflicts with the current resource state.";
            default -> ukrainian ? "Не вдалося виконати запит." : "The request could not be completed.";
        };
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setType(URI.create("about:blank"));
        problem.setInstance(URI.create(path));
        problem.setProperty("code", code);
        problem.setProperty("fieldErrors", List.of());
        return problem;
    }

    public void write(HttpServletRequest request, HttpServletResponse response, HttpStatus status, String code)
            throws IOException {
        var problem = create(status, code, request.getRequestURI(), request.getLocale());
        response.setStatus(status.value());
        response.setContentType("application/problem+json");
        response.setCharacterEncoding("UTF-8");
        // Use the same flattened fields as Spring's ProblemDetail HTTP converter.
        var body = new java.util.LinkedHashMap<String, Object>();
        body.put("type", problem.getType().toString());
        body.put("title", problem.getTitle());
        body.put("status", problem.getStatus());
        body.put("detail", problem.getDetail());
        body.put("instance", problem.getInstance().toString());
        body.putAll(problem.getProperties());
        response.getWriter().write(json.writeValueAsString(body));
    }
}