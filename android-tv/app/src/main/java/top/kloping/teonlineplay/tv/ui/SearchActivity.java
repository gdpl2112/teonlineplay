package top.kloping.teonlineplay.tv.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

import top.kloping.teonlineplay.tv.R;
import top.kloping.teonlineplay.tv.cache.HotWordsRepository;
import top.kloping.teonlineplay.tv.cache.SearchHistory;

/**
 * 首页/搜索页：输入框（系统输入法）+ 热词 + 搜索历史。
 * 遥控器可用方向键在输入框、搜索按钮、热词与历史间移动；无输入法时可依赖热词/历史完成搜索。
 */
public class SearchActivity extends BaseActivity {

    private EditText editKeyword;
    private LinearLayout layoutHot;
    private LinearLayout layoutHistory;
    private Button btnClearHistory;
    private SearchHistory history;
    private final List<String> hotWords = new ArrayList<>();
    private boolean firstStart = true;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_search);

        history = new SearchHistory(this);
        editKeyword = (EditText) findViewById(R.id.edit_keyword);
        layoutHot = (LinearLayout) findViewById(R.id.layout_hot);
        layoutHistory = (LinearLayout) findViewById(R.id.layout_history);
        btnClearHistory = (Button) findViewById(R.id.btn_clear_history);
        Button btnSearch = (Button) findViewById(R.id.btn_search);

        // 先展示固定推荐词，再异步合并榜单前 5×2
        hotWords.clear();
        hotWords.addAll(HotWordsRepository.baseWords(this));
        rebuildHotWords();

        btnSearch.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                performSearch();
            }
        });
        btnClearHistory.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                history.clear();
                rebuildHistory();
                Toast.makeText(SearchActivity.this, R.string.toast_cleared_history, Toast.LENGTH_SHORT).show();
                editKeyword.requestFocus();
            }
        });
        editKeyword.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_SEARCH
                        || actionId == EditorInfo.IME_ACTION_DONE
                        || actionId == EditorInfo.IME_NULL) {
                    performSearch();
                    return true;
                }
                return false;
            }
        });
        // 部分盒子的实体/遥控器回车不会触发 IME action，这里兜底
        editKeyword.setOnKeyListener(new View.OnKeyListener() {
            @Override
            public boolean onKey(View v, int keyCode, KeyEvent event) {
                if (event != null && event.getAction() == KeyEvent.ACTION_DOWN
                        && (keyCode == KeyEvent.KEYCODE_ENTER
                        || keyCode == KeyEvent.KEYCODE_DPAD_CENTER
                        || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER)) {
                    performSearch();
                    return true;
                }
                return false;
            }
        });

        editKeyword.requestFocus();
    }

    @Override
    protected void onResume() {
        super.onResume();
        rebuildHistory();
        maybeRefreshHotWords();
        if (!firstStart && getCurrentFocus() == null) {
            editKeyword.requestFocus();
        }
        firstStart = false;
    }

    private void maybeRefreshHotWords() {
        List<String> cached = HotWordsRepository.getCached();
        if (cached != null) {
            applyHotWords(cached);
            return;
        }
        HotWordsRepository.refreshAsync(this, new HotWordsRepository.Listener() {
            @Override
            public void onHotWords(List<String> words) {
                if (isFinishing()) {
                    return;
                }
                applyHotWords(words);
            }
        });
    }

    private void applyHotWords(List<String> words) {
        if (words == null || words.isEmpty() || words.equals(hotWords)) {
            return;
        }
        hotWords.clear();
        hotWords.addAll(words);
        rebuildHotWords();
    }

    /**
     * 推荐搜索词：固定第 1「斗罗大陆」、第 2「最强大脑」，其后为榜单前 5×2；按可用宽度自动换行。
     * 焦点原本在某个热词上时，重建后尝试恢复到同名按钮。
     */
    private void rebuildHotWords() {
        View focused = getCurrentFocus();
        String focusedWord = focused instanceof Button ? ((Button) focused).getText().toString() : null;
        layoutHot.removeAllViews();
        int maxWidth = getResources().getDisplayMetrics().widthPixels
                - Ui.dp(this, 48) * 2 - Ui.dp(this, 4);
        if (maxWidth <= 0) {
            maxWidth = Ui.dp(this, 720);
        }
        LinearLayout row = null;
        int rowWidth = 0;
        Button focusTarget = null;
        for (final String word : hotWords) {
            Button button = Ui.pillButton(this, word, 14f);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, Ui.dp(this, 36));
            params.rightMargin = Ui.dp(this, 10);
            params.bottomMargin = Ui.dp(this, 6);
            button.setLayoutParams(params);
            button.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                    View.MeasureSpec.makeMeasureSpec(Ui.dp(this, 36), View.MeasureSpec.AT_MOST));
            int buttonWidth = button.getMeasuredWidth() + params.rightMargin;
            if (row == null || (row.getChildCount() > 0 && rowWidth + buttonWidth > maxWidth)) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                layoutHot.addView(row, new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT));
                rowWidth = 0;
            }
            row.addView(button);
            rowWidth += buttonWidth;
            button.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    editKeyword.setText(word);
                    editKeyword.setSelection(word.length());
                    performSearch();
                }
            });
            if (word.equals(focusedWord)) {
                focusTarget = button;
            }
        }
        if (focusTarget != null) {
            focusTarget.requestFocus();
        } else if (focusedWord != null) {
            editKeyword.requestFocus();
        }
    }

    private void rebuildHistory() {
        layoutHistory.removeAllViews();
        List<String> words = history.list();
        btnClearHistory.setVisibility(words.isEmpty() ? View.INVISIBLE : View.VISIBLE);
        if (words.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText(R.string.history_empty);
            empty.setTextColor(getResources().getColor(R.color.text_muted));
            empty.setTextSize(14f);
            empty.setPadding(Ui.dp(this, 4), Ui.dp(this, 6), 0, 0);
            layoutHistory.addView(empty);
            return;
        }
        for (final String word : words) {
            Button row = Ui.cardButton(this, word);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 42));
            params.bottomMargin = Ui.dp(this, 8);
            row.setLayoutParams(params);
            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    editKeyword.setText(word);
                    editKeyword.setSelection(word.length());
                    performSearch();
                }
            });
            layoutHistory.addView(row);
        }
    }

    private void performSearch() {
        String keyword = editKeyword.getText() == null ? "" : editKeyword.getText().toString().trim();
        if (keyword.isEmpty()) {
            Toast.makeText(this, R.string.toast_enter_keyword, Toast.LENGTH_SHORT).show();
            return;
        }
        history.add(keyword);
        hideKeyboard();
        Intent intent = new Intent(this, ResultActivity.class);
        intent.putExtra(ResultActivity.EXTRA_KEYWORD, keyword);
        intent.putExtra(ResultActivity.EXTRA_PAGE, 1);
        startActivity(intent);
    }

    private void hideKeyboard() {
        try {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.hideSoftInputFromWindow(editKeyword.getWindowToken(), 0);
            }
        } catch (Exception ignored) {
            // 输入法异常不影响搜索
        }
    }
}
