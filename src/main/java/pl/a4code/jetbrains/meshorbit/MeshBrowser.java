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

final class MeshBrowser {
    private MeshBrowser() {
    }

    static JComponent createIfSupported(Disposable parent, VirtualFile file) {
        if (!JBCefApp.isSupported()) {
            return null;
        }
        String url = PreviewResources.pageUrl(file.getName(), JBColor.isBright());
        var handler = new PreviewRequestHandler(new PreviewResources(file.toNioPath()), url);
        JBCefBrowser browser = new JBCefBrowser();
        Disposer.register(parent, browser);
        try {
            var client = browser.getJBCefClient();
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
}
