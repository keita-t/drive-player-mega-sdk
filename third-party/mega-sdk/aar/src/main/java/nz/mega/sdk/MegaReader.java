package nz.mega.sdk;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

/**
 * <b>One MEGA account through the SDK, for reading.</b> The part of the SDK an app of this project may use, and all of it:
 * signing in, bringing the account's tree up to date, looking at the tree, asking where a file's bytes are, and ending the
 * session.
 *
 * <p>It lives in the SDK's own package because the SDK's {@code MegaApi} is visible nowhere else. Uploading, renaming,
 * moving, deleting and sharing are calls of that class, so code outside this package has no way to write them down.
 *
 * <p>Requests answer on a thread of the SDK's: a callback hands its answer on and returns, and never closes this object.
 * The reads of the tree are answered from the copy of it the SDK keeps on the device, without a request. They take the
 * lock the SDK works under, so they may wait for it.
 */
public final class MegaReader implements AutoCloseable {

    /** What a request came to: {@link MegaError}'s code, and the text or number the request answers with. */
    public interface Answer {
        void finished(int code, String text);
    }

    /** One file, folder or root, as the SDK had it when it was asked. */
    public static final class Node {
        public final long handle;
        public final long parent;
        /** {@link MegaNode#TYPE_FILE} and the other types. */
        public final int type;
        /** Null when the key of the node does not open with this account's. */
        public final String name;
        public final long size;
        /** The key of a file or folder in MEGA's base64, or null when it does not open. */
        public final String key;

        private Node(MegaNode node) {
            handle = node.getHandle();
            parent = node.getParentHandle();
            type = node.getType();
            boolean opens = type > MegaNode.TYPE_FOLDER || node.isNodeKeyDecrypted();
            name = opens ? node.getName() : null;
            size = node.getSize();
            key = opens ? node.getBase64Key() : null;
        }
    }

    private final MegaApi api;

    /** The SDK holds a listener by its native half alone, so the Java half is held here until it has been answered. */
    private final Set<MegaRequestListener> waiting = Collections.synchronizedSet(new HashSet<>());

    /** The two that hear what the SDK does by itself. */
    private final MegaRequestListener requests;
    private final MegaGlobalListener events;

    /** How often the SDK has begun to load the tree anew by itself, and whether it is at it. */
    private final AtomicLong reloads = new AtomicLong();
    private volatile boolean reloading = false;

    private boolean closed = false;

    /**
     * @param userAgent what the SDK's requests name themselves as.
     * @param directory where the SDK keeps its copy of the account's tree. Nobody else's: two readers do not share one.
     */
    public MegaReader(String userAgent, String directory) {
        MegaApi.setLogLevel(MegaApi.LOG_LEVEL_FATAL);
        api = new MegaApi(null, directory, userAgent, 0);
        requests = new MegaRequestListener() {
            @Override
            public void onRequestFinish(MegaApi source, MegaRequest request, MegaError error) {
                if (request.getType() == MegaRequest.TYPE_FETCH_NODES && error.getErrorCode() == MegaError.API_OK) reloading = false;
            }
        };
        events = new MegaGlobalListener() {
            @Override
            public void onEvent(MegaApi source, MegaEvent event) {
                if (event.getType() != MegaEvent.EVENT_RELOADING) return;
                reloading = true;
                reloads.incrementAndGet();
            }
        };
        api.addRequestListener(requests);
        api.addGlobalListener(events);
        api.useHttpsOnly(true);
    }

    /** Signs in with an email and password, and a code of the second factor when {@code code} is not null. */
    public void signIn(String email, String password, String code, Answer answer) {
        if (code == null) api.login(email, password, listener(answer));
        else api.multiFactorAuthLogin(email, password, code, listener(answer));
    }

    /** Goes on with a session {@link #session} gave earlier. */
    public void resume(String session, Answer answer) {
        api.fastLogin(session, listener(answer));
    }

    /** Loads the account's tree: from the copy on the device and what changed since, or whole. */
    public void load(Answer answer) {
        api.fetchNodes(listener(answer));
    }

    /** Answers once the tree is what it was at MEGA when this was called, or later. */
    public void catchUp(Answer answer) {
        api.catchup(listener(answer));
    }

    /** Answers with the one address the encrypted bytes of file {@code handle} are served from, over HTTPS. */
    public void address(long handle, Answer answer) {
        MegaNode node = api.getNodeByHandle(handle);
        if (node == null) answer.finished(MegaError.API_ENOENT, null);
        else api.getDownloadUrl(node, true, true, listener(answer));
    }

    /** Ends the session at MEGA, and removes the copy of the tree from the device. */
    public void signOut(Answer answer) {
        api.logout(listener(answer));
    }

    /** What {@link #resume} takes, or null when there is no session. It opens the whole account. */
    public String session() {
        return api.dumpSession();
    }

    /** The account's own handle in MEGA's base64, or null when there is no session. */
    public String user() {
        return api.getMyUserHandle();
    }

    /**
     * Which tree is there, or -1 when none is, whole: it is not loaded, the session has ended, or MEGA had too much news for
     * the SDK, which then loads the tree anew by itself and has a part of it meanwhile. What was read of the tree holds only
     * when this answers the same before and after.
     */
    public long tree() {
        long current = reloads.get();
        return reloading || !api.isFilesystemAvailable() ? -1 : current;
    }

    /** The Cloud Drive's root, or null while the tree is not loaded. */
    public Node root() {
        MegaNode node = api.getRootNode();
        return node == null ? null : new Node(node);
    }

    public Node node(long handle) {
        MegaNode node = api.getNodeByHandle(handle);
        return node == null ? null : new Node(node);
    }

    /** What lies directly in folder {@code handle}, in no order; empty for anything that is not a folder. */
    public Node[] children(long handle) {
        MegaNode folder = api.getNodeByHandle(handle);
        if (folder == null || folder.getType() == MegaNode.TYPE_FILE) return new Node[0];
        MegaNodeList list = api.getChildren(folder, MegaApi.ORDER_NONE);
        Node[] children = new Node[list.size()];
        for (int i = 0; i < children.length; i++) children[i] = new Node(list.get(i));
        return children;
    }

    /** {@code handle} as MEGA writes one. */
    public static String write(long handle) {
        return MegaApi.handleToBase64(handle);
    }

    /** The handle {@code text} is. */
    public static long read(String text) {
        return MegaApi.base64ToHandle(text);
    }

    /**
     * Stops the SDK's work for this account and waits for its thread. The session and the copy of the tree stay. Not to be
     * called from an answer: that thread is the one it waits for.
     */
    @Override
    public synchronized void close() {
        if (closed) return;
        closed = true;
        api.removeRequestListener(requests);
        api.removeGlobalListener(events);
        api.delete();
        waiting.clear();
    }

    private MegaRequestListener listener(Answer answer) {
        MegaRequestListener listener = new MegaRequestListener() {
            @Override
            public void onRequestFinish(MegaApi source, MegaRequest request, MegaError error) {
                try {
                    answer.finished(error.getErrorCode(), request.getName());
                } finally {
                    waiting.remove(this);
                }
            }
        };
        waiting.add(listener);
        return listener;
    }
}
