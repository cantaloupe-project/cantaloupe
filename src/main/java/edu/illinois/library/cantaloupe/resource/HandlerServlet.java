package edu.illinois.library.cantaloupe.resource;

import edu.illinois.library.cantaloupe.config.Configuration;
import edu.illinois.library.cantaloupe.config.Key;
import edu.illinois.library.cantaloupe.http.Method;
import edu.illinois.library.cantaloupe.http.Status;
import edu.illinois.library.cantaloupe.util.Stopwatch;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.PrintWriter;
import java.util.List;

/**
 * Front-controller Servlet that handles all requests.
 */
public class HandlerServlet extends HttpServlet {

    private static final Logger LOGGER =
            LoggerFactory.getLogger(HandlerServlet.class);

    /**
     * {@link MDC} keys populated for the duration of each request, so that
     * anything logged while handling it (e.g. errors reported to
     * Honeybadger) can be traced back to the request.
     */
    public static final String MDC_REQUEST_METHOD = "request_method";
    public static final String MDC_REQUEST_URL    = "request_url";
    public static final String MDC_REFERER        = "referer";
    public static final String MDC_USER_AGENT     = "user_agent";
    public static final String MDC_FORWARDED_FOR  = "forwarded_for";

    @Override
    protected void doDelete(HttpServletRequest request,
                            HttpServletResponse response) {
        handle(request, response);
    }

    @Override
    protected void doGet(HttpServletRequest request,
                         HttpServletResponse response) {
        handle(request, response);
    }

    @Override
    protected void doHead(HttpServletRequest request,
                          HttpServletResponse response) {
        handle(request, response);
    }

    @Override
    protected void doOptions(HttpServletRequest request,
                             HttpServletResponse response) {
        handle(request, response);
    }

    @Override
    protected void doPost(HttpServletRequest request,
                          HttpServletResponse response) {
        handle(request, response);
    }

    @Override
    protected void doPut(HttpServletRequest request,
                         HttpServletResponse response) {
        handle(request, response);
    }

    private void handle(HttpServletRequest request,
                        HttpServletResponse response) {
        final Stopwatch requestClock = new Stopwatch();

        final String path = getContextRelativePath(
                request.getRequestURI(), request.getContextPath());

        AbstractResource resource = null;

        MDC.put(MDC_REQUEST_METHOD, request.getMethod());
        MDC.put(MDC_REQUEST_URL, getRequestURL(request));
        putHeader(request, "Referer", MDC_REFERER);
        putHeader(request, "User-Agent", MDC_USER_AGENT);
        putHeader(request, "X-Forwarded-For", MDC_FORWARDED_FOR);

        try {
            Route route = Route.forPath(path);
            if (route == null) {
                throw new ResourceException(Status.NOT_FOUND,
                        "No route for path: " + path);
            }

            resource = route.getResource().getDeclaredConstructor().newInstance();
            Request iiifrequest = route.getRequest().getDeclaredConstructor(HttpServletRequest.class, List.class).newInstance(request, route.getPathArguments());
            resource.setRequest(iiifrequest);
            resource.setResponse(response);
            resource.doInit();

            final List<Method> supportedMethods =
                    List.of(resource.getSupportedMethods());
            // If the request method is HEAD and GET is supported
            if (("HEAD".equals(request.getMethod()) && supportedMethods.contains(Method.GET)) ||
                    // or if the request method is OPTIONS
                    "OPTIONS".equals(request.getMethod()) ||
                    // or if the request method is supported
                    supportedMethods.contains(Method.valueOf(request.getMethod()))) {
                switch (request.getMethod()) {
                    case "GET":
                        resource.doGET();
                        break;
                    case "HEAD":
                        resource.doHEAD();
                        break;
                    case "OPTIONS":
                        resource.doOPTIONS();
                        break;
                    case "POST":
                        resource.doPOST();
                        break;
                    case "PUT":
                        resource.doPUT();
                        break;
                    default:
                        throw new ResourceException(Status.METHOD_NOT_ALLOWED);
                }
            } else {
                throw new ResourceException(Status.METHOD_NOT_ALLOWED);
            }
        } catch (Throwable t) {
            handleError(request, response, t);
        } finally {
            LOGGER.debug("Responded to {} {} with HTTP {} in {}",
                    request.getMethod(), request.getPathInfo(),
                    response.getStatus(), requestClock);
            MDC.clear();
        }
    }

    /**
     * Adds the value of the given request header, if present, to the {@link
     * MDC} under the given key.
     */
    private static void putHeader(HttpServletRequest request,
                                  String header,
                                  String mdcKey) {
        String value = request.getHeader(header);
        if (value != null) {
            MDC.put(mdcKey, value);
        }
    }

    private static String getRequestURL(HttpServletRequest request) {
        StringBuffer url = request.getRequestURL();
        if (request.getQueryString() != null) {
            url.append("?").append(request.getQueryString());
        }
        return url.toString();
    }

    /**
     * @param fullPath    Full URI path including the context path.
     * @param contextPath Context path (path above the application root).
     * @return            Application root-relative path.
     */
    private String getContextRelativePath(String fullPath, String contextPath) {
        if (contextPath == null) {
            contextPath = "";
        }
        return fullPath.substring(contextPath.length());
    }

    private void handleError(HttpServletRequest request,
                             HttpServletResponse response,
                             Throwable t) {
        // Try to use an ErrorResource, which will render an HTML template.
        ErrorResource resource = new ErrorResource(t, request, response);
        try {
            resource.doGET();
        } catch (IllegalClientArgumentException e) {
            handleError(response, e, 400);
        } catch (Throwable t2) {
            handleError(response, t2, 500);
        }
    }

    private void handleError(HttpServletResponse response,
                             Throwable t,
                             int status) {
        response.setStatus(status);
        response.setContentType("text/plain;charset=UTF-8");
        try {
            PrintWriter writer = response.getWriter();
            writer.print("Unrecoverable error in " +
                    HandlerServlet.class.getSimpleName());
            if (isPrintingStackTraces()) {
                writer.println(":");
                writer.println("");
                t.printStackTrace(writer);
            }
        } catch (IllegalStateException e) {
            if ("STREAM".equals(e.getMessage())) {
                // This means that something was writing to the response
                // OutputStream but was interrupted, probably by the user
                // terminating the request, and trying to acquire a writer
                // above threw an exception because you aren't allowed to
                // use a writer after you've written to the output stream.
                // Anyway, no big deal, we'll just log it.
                LOGGER.debug("Failed to acquire an error writer after " +
                        "failing to fully write the response. Most " +
                        "likely this was caused by the client closing " +
                        "the connection and is not a problem.");
            }
        } catch (IOException e) {
            LOGGER.error("handleError(): {}", e.getMessage(), e);
        }
    }

    private boolean isPrintingStackTraces() {
        Configuration config = Configuration.getInstance();
        return config.getBoolean(Key.PRINT_STACK_TRACE_ON_ERROR_PAGES, false);
    }

}
