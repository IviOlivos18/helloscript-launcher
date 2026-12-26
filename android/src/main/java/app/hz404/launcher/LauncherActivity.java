package app.hz404.launcher;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.content.FileProvider;

import org.json.JSONException;

import java.io.File;
import java.io.IOException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class LauncherActivity extends Activity {
    private static final int SEARCH_ID = 0x00ff0001;
    private static final String APK_TYPE = "application/vnd.android.package-archive";

    private int coral;
    private int ink;
    private int dim;
    private int well;
    private int line;
    private int bg;

    private final ExecutorService catalogWorker = Executors.newSingleThreadExecutor();
    private final ExecutorService releaseWorker = Executors.newFixedThreadPool(3);
    private final ExecutorService downloadWorker = Executors.newSingleThreadExecutor();

    private final Map<String, ProjectState> states = new HashMap<>();
    private final Map<String, ProjectCard> cards = new HashMap<>();

    private LinearLayout selfContainer;
    private LinearLayout projectsContainer;
    private ProjectCard selfCard;
    private EditText search;
    private TextView emptySearch;

    private Catalog currentCatalog;
    private String downloadingId;
    private File pendingApk;
    private String pendingProjectId;
    private boolean awaitingPermission;
    private boolean restyle;

    private static final class ProjectState {
        Release latest;
        String error;
        boolean checking;
        long checkedAt;
        boolean downloading;
        int progress;
        File downloadedApk;
        String downloadedVersion;
    }

    private final class ProjectCard {
        final Project project;
        final boolean isSelf;
        final LinearLayout root;
        final Button primaryButton;
        final Button secondaryButton;
        final ProgressBar progressBar;
        final TextView statusView;

        ProjectCard(Project project, boolean isSelf) {
            this.project = project;
            this.isSelf = isSelf;

            root = new LinearLayout(LauncherActivity.this);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setPadding(dp(18), dp(18), dp(18), dp(18));
            root.setBackground(box(well, line, 14));

            if (isSelf) {
                TextView title = new TextView(LauncherActivity.this);
                title.setText("Hay una versión nueva del launcher");
                title.setTextSize(14);
                title.setTextColor(ink);
                title.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
                root.addView(title);
            } else {
                LinearLayout top = new LinearLayout(LauncherActivity.this);
                top.setOrientation(LinearLayout.HORIZONTAL);
                top.setGravity(Gravity.CENTER_VERTICAL);
                root.addView(top);

                TextView iconBadge = new TextView(LauncherActivity.this);
                iconBadge.setText(project.mark());
                iconBadge.setContentDescription(project.name);
                iconBadge.setTextSize(18);
                iconBadge.setTextColor(contrastInk(project.color));
                iconBadge.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
                iconBadge.setGravity(Gravity.CENTER);
                iconBadge.setBackground(box(project.color, project.color, 12));
                top.addView(iconBadge, new LinearLayout.LayoutParams(dp(56), dp(56)));

                LinearLayout titleCol = new LinearLayout(LauncherActivity.this);
                titleCol.setOrientation(LinearLayout.VERTICAL);
                LinearLayout.LayoutParams titleColLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                titleColLp.leftMargin = dp(14);
                top.addView(titleCol, titleColLp);

                TextView title = new TextView(LauncherActivity.this);
                title.setText(project.name);
                title.setTextSize(20);
                title.setTextColor(ink);
                title.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
                titleCol.addView(title);

                if (project.about != null && !project.about.trim().isEmpty()) {
                    TextView subtitle = new TextView(LauncherActivity.this);
                    subtitle.setText(project.about.trim());
                    subtitle.setTextSize(13);
                    subtitle.setTextColor(dim);
                    subtitle.setTypeface(Typeface.MONOSPACE);
                    titleCol.addView(subtitle);
                }
            }

            primaryButton = new Button(LauncherActivity.this);
            primaryButton.setAllCaps(false);
            primaryButton.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            primaryButton.setMinHeight(dp(48));
            primaryButton.setMinimumHeight(dp(48));
            primaryButton.setPadding(dp(16), dp(10), dp(16), dp(10));
            add(root, primaryButton, isSelf ? 12 : 16);

            secondaryButton = new Button(LauncherActivity.this);
            secondaryButton.setAllCaps(false);
            secondaryButton.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            secondaryButton.setTextColor(ink);
            secondaryButton.setBackground(box(bg, line, 10));
            secondaryButton.setMinHeight(dp(48));
            secondaryButton.setMinimumHeight(dp(48));
            secondaryButton.setPadding(dp(16), dp(10), dp(16), dp(10));
            add(root, secondaryButton, 10);

            progressBar = new ProgressBar(LauncherActivity.this, null, android.R.attr.progressBarStyleHorizontal);
            progressBar.setMax(100);
            progressBar.setProgressTintList(ColorStateList.valueOf(coral));
            progressBar.setVisibility(View.GONE);
            add(root, progressBar, 14);

            statusView = new TextView(LauncherActivity.this);
            statusView.setTextColor(dim);
            statusView.setTextSize(13);
            statusView.setTypeface(Typeface.MONOSPACE);
            statusView.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            add(root, statusView, 10);
        }

        void bind(ProjectState state) {
            PackageManager pm = getPackageManager();
            String installed = project.installed(pm);

            if (installed != null && installed.equals(state.downloadedVersion)) {
                state.downloadedApk = null;
                state.downloadedVersion = null;
            }

            if (isSelf) {
                boolean hasUpdate = state.latest != null && state.latest.newerThan(installed);
                boolean show = hasUpdate || state.downloading || state.downloadedApk != null || state.error != null;
                root.setVisibility(show ? View.VISIBLE : View.GONE);
                secondaryButton.setVisibility(View.GONE);
                if (!show) return;

                primaryButton.setText(state.downloadedApk != null ? "Instalar" : "Actualizar");
                primaryButton.setBackground(box(coral, coral, 10));
                primaryButton.setTextColor(0xff0f0f11);
                primaryButton.setEnabled(downloadingId == null);
                primaryButton.setAlpha(downloadingId == null ? 1f : 0.45f);
                primaryButton.setOnClickListener(v -> onPrimaryAction(project, state));
                bindProgressAndStatus(state, installed);
                return;
            }

            if (!project.onPhone()) {
                primaryButton.setVisibility(View.GONE);
                secondaryButton.setVisibility(View.GONE);
                progressBar.setVisibility(View.GONE);
                statusView.setVisibility(View.VISIBLE);
                statusView.setText("Todavía no está para teléfono");
                return;
            }

            boolean hasUpdate = state.latest != null && state.latest.newerThan(installed);
            if (installed == null) {
                primaryButton.setVisibility(View.VISIBLE);
                primaryButton.setText("Instalar");
                primaryButton.setBackground(box(coral, coral, 10));
                primaryButton.setTextColor(0xff0f0f11);
                primaryButton.setEnabled(downloadingId == null);
                primaryButton.setAlpha(downloadingId == null ? 1f : 0.45f);
                primaryButton.setOnClickListener(v -> onPrimaryAction(project, state));

                secondaryButton.setVisibility(View.GONE);
            } else if (hasUpdate || state.downloadedApk != null) {
                primaryButton.setVisibility(View.VISIBLE);
                primaryButton.setText(state.downloadedApk != null ? "Instalar" : "Actualizar");
                primaryButton.setBackground(box(coral, coral, 10));
                primaryButton.setTextColor(0xff0f0f11);
                primaryButton.setEnabled(downloadingId == null);
                primaryButton.setAlpha(downloadingId == null ? 1f : 0.45f);
                primaryButton.setOnClickListener(v -> onPrimaryAction(project, state));

                secondaryButton.setVisibility(View.VISIBLE);
                secondaryButton.setText("Abrir");
                secondaryButton.setEnabled(true);
                secondaryButton.setOnClickListener(v -> openProject(project));
            } else {
                primaryButton.setVisibility(View.VISIBLE);
                primaryButton.setText("Abrir");
                primaryButton.setAlpha(1f);
                primaryButton.setBackground(box(bg, line, 10));
                primaryButton.setTextColor(ink);
                primaryButton.setEnabled(true);
                primaryButton.setOnClickListener(v -> openProject(project));

                secondaryButton.setVisibility(View.GONE);
            }

            bindProgressAndStatus(state, installed);
        }

        private void bindProgressAndStatus(ProjectState state, String installed) {
            if (state.downloading) {
                progressBar.setVisibility(View.VISIBLE);
                progressBar.setIndeterminate(state.progress < 0);
                if (state.progress >= 0) progressBar.setProgress(state.progress);
                statusView.setVisibility(View.VISIBLE);
                statusView.setText(state.progress < 0
                    ? "Buscando la versión de Android…"
                    : "Descargando " + project.name + " (" + state.progress + "%)…");
                return;
            }

            progressBar.setVisibility(View.GONE);
            if (state.error != null) {
                statusView.setVisibility(View.VISIBLE);
                statusView.setText(state.error);
            } else if (state.downloadedApk != null) {
                statusView.setVisibility(View.VISIBLE);
                statusView.setText("La APK está lista para instalar.");
            } else if (installed != null && !installed.isEmpty()) {
                statusView.setVisibility(View.VISIBLE);
                statusView.setText("Versión " + installed);
            } else if (state.latest != null) {
                statusView.setVisibility(View.VISIBLE);
                statusView.setText("Disponible · versión " + state.latest.version);
            } else if (state.checking) {
                statusView.setVisibility(View.VISIBLE);
                statusView.setText("Comprobando versión…");
            } else {
                statusView.setVisibility(View.GONE);
            }
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        boolean dark = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
            == Configuration.UI_MODE_NIGHT_YES;
        bg = dark ? 0xff171719 : 0xfff6f4ef;
        well = dark ? 0xff0f0f11 : 0xffffffff;
        line = dark ? 0xff3c3c41 : 0xffd4d0c8;
        ink = dark ? 0xfff5f0e8 : 0xff18181b;
        dim = dark ? 0xffa4a09c : 0xff6e6a64;
        coral = dark ? 0xffff9576 : 0xffe86f4c;

        getWindow().setStatusBarColor(bg);
        getWindow().setNavigationBarColor(bg);
        if (!dark) {
            getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        }

        ScrollView screen = new ScrollView(this);
        screen.setBackgroundColor(bg);
        screen.setFillViewport(true);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        final int baseLeft = dp(22);
        final int baseTop = dp(24);
        final int baseRight = dp(22);
        final int baseBottom = dp(24);
        content.setPadding(baseLeft, baseTop, baseRight, baseBottom);
        screen.setOnApplyWindowInsetsListener((view, insets) -> {
            content.setPadding(
                baseLeft + insets.getSystemWindowInsetLeft(),
                baseTop + insets.getSystemWindowInsetTop(),
                baseRight + insets.getSystemWindowInsetRight(),
                baseBottom + insets.getSystemWindowInsetBottom());
            return insets;
        });
        screen.addView(content, new ScrollView.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        content.addView(header);

        TextView brand = new TextView(this);
        brand.setText("HelloScript Launcher");
        brand.setTextSize(18);
        brand.setTextColor(ink);
        brand.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        header.addView(brand, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView badge = new TextView(this);
        badge.setText("Android");
        badge.setTextSize(12);
        badge.setTextColor(dim);
        badge.setTypeface(Typeface.MONOSPACE);
        badge.setPadding(dp(10), dp(4), dp(10), dp(4));
        badge.setBackground(box(well, line, 12));
        LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        badgeLp.leftMargin = dp(12);
        header.addView(badge, badgeLp);

        search = new EditText(this);
        search.setId(SEARCH_ID); // Con id, Android conserva lo escrito al cambiar el tema.
        search.setHint("Buscar aplicación…");
        search.setHintTextColor(dim);
        search.setTextColor(ink);
        search.setTextSize(14);
        search.setTypeface(Typeface.MONOSPACE);
        search.setSingleLine(true);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setMinHeight(dp(48));
        search.setPadding(dp(14), dp(12), dp(14), dp(12));
        search.setBackground(box(well, line, 12));
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                filterCards();
            }
        });
        add(content, search, 16);
        // Para que el teclado no salga solo al abrir.
        content.setFocusableInTouchMode(true);

        selfContainer = new LinearLayout(this);
        selfContainer.setOrientation(LinearLayout.VERTICAL);
        add(content, selfContainer, 18);

        projectsContainer = new LinearLayout(this);
        projectsContainer.setOrientation(LinearLayout.VERTICAL);
        add(content, projectsContainer, 4);

        emptySearch = new TextView(this);
        emptySearch.setText("No se encontraron aplicaciones.");
        emptySearch.setTextColor(dim);
        emptySearch.setTextSize(13);
        emptySearch.setTypeface(Typeface.MONOSPACE);
        emptySearch.setGravity(Gravity.CENTER);
        emptySearch.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        emptySearch.setVisibility(View.GONE);
        add(content, emptySearch, 24);

        setContentView(screen);
    }

    @Override
    protected void onResume() {
        super.onResume();
        restyleWhenIdle();
        refreshCatalog();
        if (awaitingPermission) {
            awaitingPermission = false;
            if (getPackageManager().canRequestPackageInstalls() && pendingApk != null) {
                launchInstaller(pendingProjectId, pendingApk);
            }
        }
    }

    /** El tema o el tamaño de letra cambian la pantalla entera, pero no a mitad de una descarga. */
    @Override
    public void onConfigurationChanged(Configuration now) {
        super.onConfigurationChanged(now);
        restyle = true;
        restyleWhenIdle();
    }

    private void restyleWhenIdle() {
        if (restyle && downloadingId == null && !awaitingPermission) {
            restyle = false;
            recreate();
        }
    }

    @Override
    protected void onDestroy() {
        catalogWorker.shutdownNow();
        releaseWorker.shutdownNow();
        downloadWorker.shutdownNow();
        super.onDestroy();
    }

    private void refreshCatalog() {
        Catalog known = Catalog.known(getFilesDir());
        applyCatalog(known, false);

        catalogWorker.execute(() -> {
            try {
                Catalog fresh = Catalog.fetch(getFilesDir());
                onUi(() -> applyCatalog(fresh, true));
            } catch (IOException e) {
                onUi(() -> checkAllReleases(known));
            }
        });
    }

    private void applyCatalog(Catalog catalog, boolean checkReleases) {
        currentCatalog = catalog;
        rebuildCards(catalog);
        if (checkReleases) {
            checkAllReleases(catalog);
        }
    }

    private void rebuildCards(Catalog catalog) {
        selfContainer.removeAllViews();
        selfCard = null;
        if (catalog.self != null && catalog.self.onPhone()) {
            selfCard = new ProjectCard(catalog.self, true);
            selfContainer.addView(selfCard.root, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            selfCard.bind(stateFor(catalog.self.id));
        }

        projectsContainer.removeAllViews();
        cards.clear();
        List<Project> projects = catalog.projects;
        for (Project project : projects) {
            ProjectCard card = new ProjectCard(project, false);
            cards.put(project.id, card);
            add(projectsContainer, card.root, 16);
            card.bind(stateFor(project.id));
        }
        filterCards();
    }

    /** Deja a la vista solo lo que coincide con el buscador. */
    private void filterCards() {
        String query = search.getText().toString();
        boolean any = false;
        for (ProjectCard card : cards.values()) {
            boolean match = card.project.matches(query);
            card.root.setVisibility(match ? View.VISIBLE : View.GONE);
            any |= match;
        }
        emptySearch.setVisibility(any || cards.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void checkAllReleases(Catalog catalog) {
        if (catalog.self != null && catalog.self.onPhone()) {
            checkRelease(catalog.self);
        }
        for (Project project : catalog.projects) {
            if (project.onPhone()) {
                checkRelease(project);
            }
        }
    }

    private void checkRelease(Project project) {
        ProjectState state = stateFor(project.id);
        // GitHub limita las consultas por hora: no se repite la misma cada vez que se vuelve a la app.
        if (state.checking || state.downloading || System.currentTimeMillis() - state.checkedAt < 10 * 60_000L) return;
        state.checking = true;
        refreshCard(project.id);

        releaseWorker.execute(() -> {
            try {
                Release latest = Release.latest(project);
                onUi(() -> {
                    state.latest = latest;
                    state.checkedAt = System.currentTimeMillis();
                    state.checking = false;
                    refreshCard(project.id);
                });
            } catch (IOException | JSONException e) {
                onUi(() -> {
                    state.checking = false;
                    refreshCard(project.id);
                });
            }
        });
    }

    private void onPrimaryAction(Project project, ProjectState state) {
        if (state.downloadedApk != null) {
            if (state.downloadedApk.isFile()) {
                launchInstaller(project.id, state.downloadedApk);
                return;
            }
            state.downloadedApk = null;
            state.downloadedVersion = null;
        }
        startDownload(project, state);
    }

    private void startDownload(Project project, ProjectState state) {
        if (downloadingId != null) return;
        downloadingId = project.id;
        state.downloading = true;
        state.progress = -1;
        state.error = null;
        refreshAllCards();

        downloadWorker.execute(() -> {
            try {
                Release release = state.latest != null ? state.latest : Release.latest(project);
                state.latest = release;
                onUi(() -> {
                    state.progress = 0;
                    refreshCard(project.id);
                });
                File apk = release.download(new File(getCacheDir(), "install"), getPackageManager(),
                    percent -> onUi(() -> {
                        state.progress = percent;
                        refreshCard(project.id);
                    }));
                onUi(() -> {
                    downloadingId = null;
                    state.downloading = false;
                    state.downloadedApk = apk;
                    state.downloadedVersion = release.version;
                    refreshAllCards();
                    launchInstaller(project.id, apk);
                });
            } catch (UnknownHostException | SocketTimeoutException e) {
                onUi(() -> finishDownloadWithError(project.id,
                    "Conéctate a Internet para descargar " + project.name + " e inténtalo de nuevo."));
            } catch (IOException e) {
                onUi(() -> finishDownloadWithError(project.id, e.getMessage()));
            } catch (JSONException | NoSuchAlgorithmException e) {
                onUi(() -> finishDownloadWithError(project.id,
                    "No se pudo verificar la versión de " + project.name + "."));
            }
        });
    }

    private void finishDownloadWithError(String projectId, String message) {
        downloadingId = null;
        ProjectState state = stateFor(projectId);
        state.downloading = false;
        state.error = message;
        refreshAllCards();
    }

    private void launchInstaller(String projectId, File apk) {
        ProjectState state = stateFor(projectId);
        if (!apk.isFile()) {
            state.downloadedApk = null;
            state.downloadedVersion = null;
            state.error = "Vuelve a descargar la APK para instalarla.";
            refreshCard(projectId);
            return;
        }
        try {
            if (!getPackageManager().canRequestPackageInstalls()) {
                pendingApk = apk;
                pendingProjectId = projectId;
                awaitingPermission = true;
                state.error = "En Ajustes, autoriza las instalaciones desde HelloScript Launcher.";
                refreshCard(projectId);
                startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + getPackageName())));
                return;
            }
            pendingApk = null;
            pendingProjectId = null;
            state.error = null;
            refreshCard(projectId);
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".install", apk);
            Intent prompt = new Intent(Intent.ACTION_VIEW);
            prompt.setDataAndType(uri, APK_TYPE);
            prompt.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(prompt);
        } catch (ActivityNotFoundException | SecurityException e) {
            awaitingPermission = false;
            state.error = "Android no pudo abrir el instalador de paquetes.";
            refreshCard(projectId);
        }
    }

    private void openProject(Project project) {
        Intent opener = project.opener(getPackageManager());
        if (opener != null) {
            try {
                startActivity(opener);
            } catch (ActivityNotFoundException e) {
                ProjectState state = stateFor(project.id);
                state.error = "No se pudo abrir " + project.name + ".";
                refreshCard(project.id);
            }
        }
    }

    private ProjectState stateFor(String id) {
        ProjectState state = states.get(id);
        if (state == null) {
            state = new ProjectState();
            states.put(id, state);
        }
        return state;
    }

    private void refreshCard(String projectId) {
        if (selfCard != null && selfCard.project.id.equals(projectId)) {
            selfCard.bind(stateFor(projectId));
        }
        ProjectCard card = cards.get(projectId);
        if (card != null) {
            card.bind(stateFor(projectId));
        }
    }

    private void refreshAllCards() {
        if (currentCatalog == null) return;
        if (selfCard != null) {
            selfCard.bind(stateFor(selfCard.project.id));
        }
        for (ProjectCard card : cards.values()) {
            card.bind(stateFor(card.project.id));
        }
    }

    private void onUi(Runnable work) {
        runOnUiThread(() -> {
            if (!isDestroyed()) work.run();
        });
    }

    private GradientDrawable box(int fill, int stroke, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setStroke(dp(1), stroke);
        d.setCornerRadius(dp(radiusDp));
        return d;
    }

    private void add(LinearLayout parent, View view, int topMarginDp) {
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        layout.topMargin = dp(topMarginDp);
        parent.addView(view, layout);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private static int contrastInk(int color) {
        double luminance = (0.299 * Color.red(color) + 0.587 * Color.green(color) + 0.114 * Color.blue(color));
        return luminance > 160 ? 0xff0f0f11 : 0xffffffff;
    }
}
