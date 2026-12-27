package pl.a4code.jetbrains.meshorbit;

import com.intellij.openapi.Disposable;
import com.intellij.openapi.util.Disposer;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.ui.JBColor;
import com.intellij.ui.jcef.JBCefApp;
import com.intellij.ui.jcef.JBCefBrowser;
import org.cef.browser.CefBrowser;
import org.cef.browser.CefFrame;
import org.cef.handler.CefLifeSpanHandlerAdapter;

import javax.swing.JComponent;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

final class MeshBrowser {
    private MeshBrowser() {
    }

    static JComponent createIfSupported(Disposable parent, VirtualFile file) {
        Path path = file.toNioPath();
        return createIfSupported(parent, path, path);
    }

    static boolean isSupported() {
        return JBCefApp.isSupported();
    }

    static JComponent createIfSupported(Disposable parent, Path file, Path source) {
        if (!isSupported()) {
            return null;
        }
        boolean light = JBColor.isBright();
        String sourceName = file.equals(source) ? null : source.getFileName().toString();
        String url = PreviewResources.pageUrl(file.getFileName().toString(), light, sourceName, fileSize(source));
        var launchers = new PreviewLaunchers(source, light);
        JBCefBrowser browser = new JBCefBrowser();
        try {
            Disposer.register(parent, browser);
            var client = browser.getJBCefClient();
            var handler = new PreviewRequestHandler(new PreviewResources(file, launchers), url,
                    launchers, browser.getComponent());
            client.getCefClient().addRequestHandler(handler);
            client.addLifeSpanHandler(new CefLifeSpanHandlerAdapter() {
                @Override
                public boolean onBeforePopup(CefBrowser browser, CefFrame frame, String targetUrl, String targetFrameName) {
                    return true;
                }
            }, browser.getCefBrowser());
            browser.loadURL(url);
            return browser.getComponent();
        } catch (RuntimeException | LinkageError error) {
            Disposer.dispose(browser);
            throw error;
        }
    }

    private static long fileSize(Path source) {
        try {
            return Files.size(source);
        } catch (IOException ignored) {
            return -1;
        }
    }
}
