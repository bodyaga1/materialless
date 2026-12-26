"""Pin the editor's reorder assumptions to the actual adapter and drag lifecycle."""
from pathlib import Path

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java"


def test_main_menu_editor_uses_actual_drag_and_section_boundaries():
    editor = (JAVA / "app/exteraless/settings/OpenExteraAppNavigationActivity.java").read_text(encoding="utf-8")
    adapter = (JAVA / "org/telegram/ui/Components/UniversalAdapter.java").read_text(encoding="utf-8")
    recycler = (JAVA / "org/telegram/ui/Components/UniversalRecyclerView.java").read_text(encoding="utf-8")

    start = java_block(adapter, "public int reorderSectionStart()")
    end = java_block(adapter, "public void reorderSectionEnd()")
    call = java_block(adapter, "private void callReorder(int id)")
    assert "currentReorderSection.start = items.size()" in start
    assert "return reorderSections.size() - 1" in start
    assert "currentReorderSection.end = end" in end
    assert "new ArrayList(items.subList(section.start, section.end + 1))" in call

    lifecycle = java_block(recycler, "public void onSelectedChanged(RecyclerView.ViewHolder viewHolder, int actionState)")
    assert lifecycle.index("adapter.reorderDone()") < lifecycle.index("onReorderEnd(reorderingViewHolder)")
    assert lifecycle.index("actionState == ItemTouchHelper.ACTION_STATE_DRAG") < lifecycle.index("onReorderStart(viewHolder)")
    view = java_block(editor, "public View createView(Context context)")
    assert view.index("menuViewOwner = ownerToken") < view.index("new UniversalRecyclerView(")
    assert "if (menuViewOwner == ownerToken && !isFinished) fillItems(items, adapter)" in view
    assert "protected void onReorderStart(RecyclerView.ViewHolder holder)" in view
    assert "if (listView == this) beginMenuReorder(adapter.getReorderSectionId(holder.getAdapterPosition()))" in view
    assert "protected void onReorderEnd(RecyclerView.ViewHolder holder)" in view and "if (listView == this) finishMenuReorder()" in view
    assert "final UniversalRecyclerView reorderOwner = listView" in view
    assert "if (listView == reorderOwner) onReordered(section, rows)" in view

    section = java_block(editor, "private MenuSectionSnapshot addMenuSection(")
    assert section.index("items.add(UItem.asHeader(title))") < section.index("adapter.reorderSectionStart()")
    assert section.index("adapter.reorderSectionEnd()") < section.index("UItem.asButton(ID_ADD_DIVIDER,")
    assert "fullRowIds.add(id)" in section and "renderedRows.add(row)" in section
    reorder = java_block(editor, "private void onReordered(int section, ArrayList<UItem> reordered)")
    assert "snapshot != menuRenderSnapshot" in reorder and "oldSection.renderedRows.get(row)" in reorder
    assert "isFinished || isPaused() || !isLastFragment()" in reorder and "activity.isDestroyed()" in reorder
    refresh = java_block(editor, "private void finishMenuReorder()")
    assert refresh.index("if (target.isReordering())") < refresh.index("target.adapter.update(true)")
    reject = java_block(editor, "private void rejectMenuReorder()")
    assert "menuRenderSnapshot = null" in reject
    assert reorder.index("MainMenuReorder.merge(") < reorder.index("MainMenuLayout.save(")
