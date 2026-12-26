package pl.a4code.jetbrains.meshorbit;

import org.cef.browser.CefBrowser;
import org.cef.browser.CefFrame;
import org.cef.callback.CefCallback;
import org.cef.handler.CefRequestHandlerAdapter;
import org.cef.handler.CefResourceHandler;
import org.cef.handler.CefResourceHandlerAdapter;
import org.cef.handler.CefResourceRequestHandler;
import org.cef.handler.CefResourceRequestHandlerAdapter;
import org.cef.misc.BoolRef;
import org.cef.misc.IntRef;
import org.cef.misc.StringRef;
import org.cef.network.CefRequest;
import org.cef.network.CefResponse;

import javax.swing.JComponent;
import java.io.IOException;

final class PreviewRequestHandler extends CefRequestHandlerAdapter {
    private static final String CONTENT_POLICY = "default-src 'none'; script-src 'self'; style-src 'self'; "
            + "img-src 'self' data: blob:; connect-src 'self' data: blob:; worker-src blob:; "
            + "base-uri 'none'; form-action 'none'; frame-ancestors 'none'";

    private final PreviewResources resources;
    private final String pageUrl;
    private final PreviewLaunchers launchers;
    private final JComponent component;

    PreviewRequestHandler(PreviewResources resources, String pageUrl, PreviewLaunchers launchers, JComponent component) {
        this.resources = resources;
        this.pageUrl = pageUrl;
        this.launchers = launchers;
        this.component = component;
    }

    @Override
    public boolean onBeforeBrowse(CefBrowser browser, CefFrame frame, CefRequest request,
                                  boolean userGesture, boolean isRedirect) {
        String target = request.getURL();
        if (pageUrl.equals(target)) return false;
        // Only a click or keyboard activation in this editor can start a desktop app.
        if (userGesture && !isRedirect && frame != null && frame.isMain()
                && pageUrl.equals(frame.getURL()) && "GET".equals(request.getMethod())) {
            launchers.open(target, component);
        }
        return true;
    }

    @Override
    public CefResourceRequestHandler getResourceRequestHandler(CefBrowser browser, CefFrame frame,
            CefRequest request, boolean isNavigation, boolean isDownload, String requestInitiator,
            BoolRef disableDefaultHandling) {
        // Embedded textures may use Chromium's in-memory data and blob URLs.
        String url = request.getURL();
        if (!isNavigation && !isDownload && (url.startsWith("data:") || url.startsWith("blob:" + PreviewResources.ORIGIN + "/"))) {
            return null;
        }
        disableDefaultHandling.set(true);
        return new CefResourceRequestHandlerAdapter() {
            @Override
            public CefResourceHandler getResourceHandler(CefBrowser browser, CefFrame frame, CefRequest request) {
                return new StreamHandler(resources);
            }
        };
    }

    private static final class StreamHandler extends CefResourceHandlerAdapter {
        private final PreviewResources resources;
        private PreviewResources.Resource resource;

        StreamHandler(PreviewResources resources) {
            this.resources = resources;
        }

        @Override
        public boolean processRequest(CefRequest request, CefCallback callback) {
            if ("GET".equals(request.getMethod())) {
                try {
                    resource = resources.open(request.getURL());
                } catch (IOException ignored) {
                    // A missing or unreadable local dependency is reported to the viewer as a 404.
                }
            }
            callback.Continue();
            return true;
        }

        @Override
        public void getResponseHeaders(CefResponse response, IntRef length, StringRef redirectUrl) {
            response.setStatus(resource == null ? 404 : 200);
            response.setMimeType(resource == null ? "text/plain" : resource.mimeType());
            response.setHeaderByName("Content-Security-Policy", CONTENT_POLICY, true);
            response.setHeaderByName("X-Content-Type-Options", "nosniff", true);
            response.setHeaderByName("Cache-Control", "no-store", true);
            length.set(resource == null ? 0 : -1);
        }

        @Override
        public boolean readResponse(byte[] dataOut, int bytesToRead, IntRef bytesRead, CefCallback callback) {
            if (resource != null) {
                try {
                    int read = resource.stream().read(dataOut, 0, bytesToRead);
                    if (read > 0) {
                        bytesRead.set(read);
                        return true;
                    }
                } catch (IOException ignored) {
                    // Terminate the stream when the backing file becomes unreadable.
                }
            }
            bytesRead.set(0);
            cancel();
            return false;
        }

        @Override
        public void cancel() {
            if (resource != null) {
                try {
                    resource.close();
                } catch (IOException ignored) {
                    // The request is already finished or canceled.
                } finally {
                    resource = null;
                }
            }
        }
    }
}
