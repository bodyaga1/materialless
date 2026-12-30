"""Regression probes for native (not materialless) gift preview and collection naming."""
from pathlib import Path
import shutil
import subprocess

import pytest

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
UI = ROOT / "TMessagesProj/src/main/java/org/telegram/ui"
PROFILE_GIFTS = (UI / "Gifts/ProfileGiftsContainer.java").read_text()
GIFT_SHEET = (UI / "Gifts/GiftSheet.java").read_text()
OPTIONS = (UI / "Components/ItemOptions.java").read_text()


@pytest.mark.skipif(not shutil.which("javac"), reason="host JDK required")
def test_compact_gift_geometry_fits_viewport_and_native_menu(tmp_path):
    probe = tmp_path / "GiftPreviewProbe.java"
    probe.write_text(r'''
import org.telegram.ui.Gifts.GiftPreviewGeometry;
public class GiftPreviewProbe {
    static void expect(boolean v, String m) { if (!v) throw new AssertionError(m); }
    public static void main(String[] args) {
        for(float d:new float[]{.75f,1f,1.3f,2f,2.625f,3.5f,4f}) {
            for(int wdp:new int[]{160,240,320,393,600,840,1200})
                for(int hdp:new int[]{112,144,192,240,320,480,680,850,1200})
                    for(boolean unique:new boolean[]{false,true}) {
                        int w=Math.round(wdp*d), h=Math.round(hdp*d), padding=Math.round(16*d);
                        GiftPreviewGeometry.Fit f=GiftPreviewGeometry.fit(w,h,d,unique,padding);
                        expect(f.width()>0 && f.width()<=w, "bounded width");
                        expect(f.width()<=Math.round(320*d),"tablet doesn't stretch preview");
                        expect(f.cardHeight()>0 && f.menuMaxHeight()>padding,"card and menu remain visible");
                        for(int rows=1;rows<=20;rows++){
                            int menu=Math.min(f.menuMaxHeight(),Math.round(48*d)*rows+padding);
                            int top=f.top(h,menu,padding);
                            int end=top+f.cardHeight()+f.gap()+menu-padding;
                            expect(top>=f.verticalMargin() && end<=h-f.verticalMargin(),"stack fits: "+wdp+"x"+hdp);
                            expect(Math.abs(top-(h-end))<=1,"centered equal vertical margins");
                        }
                        float captionScale=GiftPreviewGeometry.captionScale(f.cardHeight(),d);
                        expect(captionScale>0 && captionScale<=1,"short footer scales down safely");
                        float footer=unique?Math.round(63*d)*captionScale:0;
                        if(f.cardHeight()>footer+Math.round(16*d)){
                            float size=GiftPreviewGeometry.artSize(f.width(),f.cardHeight(),footer,112*d,8*d);
                            expect(size>0 && size<=112*d+.001f,"real animation stays bounded");
                            expect(size+footer+16*d<=f.cardHeight()+1.1f,"art leaves room for serial");
                        }
                    }
        }
        GiftPreviewGeometry.Fit normal=GiftPreviewGeometry.fit(360,780,1,false,16);
        GiftPreviewGeometry.Fit unique=GiftPreviewGeometry.fit(360,780,1,true,16);
        expect(normal.cardHeight()<unique.cardHeight(),"normal gift has compact card");
        expect(normal.width()==unique.width(),"same aligned action width");
    }
}
''')
    subprocess.run(["javac", "-d", str(tmp_path), str(UI / "Gifts/GiftPreviewGeometry.java"), str(probe)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "GiftPreviewProbe"], check=True)


def test_native_long_press_uses_same_gift_cell_and_native_actions():
    entry = java_block(PROFILE_GIFTS, "public boolean onItemLongPress(UItem item")
    assert "view instanceof GiftSheet.GiftCell" in entry
    assert "item.object instanceof TL_stars.SavedStarGift" in entry
    assert "ItemOptions.makeOptions(parent.fragment, view, true)" in entry  # native main scroll + swipe-back
    assert "o.useCompactGiftPreview(savedStarGift.gift instanceof TL_stars.TL_starGiftUnique)" in entry
    assert "BuiltInFeatures.expressiveSettings()" in entry and "o.animateToSize(" in entry
    assert "o.hideScrimUnder()" in entry and "startAnimation(true)" in entry
    # Native collection membership, pin, wear, send/share, hidden/visible and transfer remain guarded.
    for original in (
        "parent.collections.isMine()", "parent.collections.createCollection(name",
        "parent.collections.addGift(collection.collection_id, savedStarGift, true)",
        "parent.collections.removeGift(collection.collection_id, savedStarGift)",
        "o.openSwipeback(so)", "parent.canReorder()", "list.togglePinned(savedStarGift, newPinned",
        "isMineWithActions(currentAccount, DialogObject.getPeerDialogId(gift.owner_id))",
        ".toggleWear(false)", "AndroidUtilities.addToClipboard(link)", ".onSharePressed(null)",
        "isMineWithActions(currentAccount, parent.dialogId)", "savedStarGift.unsaved = !savedStarGift.unsaved",
        "req.stargift = list.getInput(savedStarGift)", "req.unsave = savedStarGift.unsaved",
        "DialogObject.getPeerDialogId(gift.owner_id) == selfId", "o.addIf(canTransfer",
        ".openTransfer()", "parent.collections.removeGift(list.collectionId, savedStarGift)",
    ):
        assert original in entry, original
    show = java_block(OPTIONS, "public ItemOptions show()")
    assert "container.getWindowVisibleDisplayFrame(giftViewport)" in show
    assert "giftFit = GiftPreviewGeometry.fit(" in show
    assert "maxHeight = giftFit.menuMaxHeight()" in show
    assert "lastLayout.getItemAt(i).getLayoutParams().width = animateToWidth" in show
    assert "lastLayout.getSwipeBack().getChildAt(i).getLayoutParams().width = animateToWidth" in show
    assert "+ giftFit.cardHeight() + giftFit.gap() - layoutPadding.top" in show
    assert "dimView.moveToX - layoutPadding.left" in show
    assert "giftCell.customDrawPreview(this, canvas, w, h, dimProgress)" in OPTIONS
    assert "customDraw(view, canvas, width, height, progress, false)" in GIFT_SHEET
    render = java_block(GIFT_SHEET, "private void customDraw(View view")
    for original in ("getUniqueStarGift()", "receiver.draw(canvas)", "avatarView.draw(canvas)",
                     "ribbon.draw(canvas)", "gift.title", "Gift2CollectionNumber", "gift.num"):
        assert original in render
    assert "cardBackground.copyBounds(previewOriginalBounds)" in render
    assert "cardBackground.setBounds(previewOriginalBounds)" in render
    assert "receiver.setImageCoords(originalX, originalY, originalWidth, originalHeight)" in render
    assert "previewClip.addRoundRect" in render
    backdrop = java_block(GIFT_SHEET, "private void draw(Canvas canvas, float largerParticlesAlpha")
    assert "previewProgress == 0f" in backdrop
    assert "backdrop.center_color" in backdrop and "backdrop.edge_color" in backdrop
    assert "StarGiftPatterns.drawPattern" in backdrop
    assert "paint.setColor(originalColor)" in backdrop


def test_native_collection_name_entry_retains_original_12_char_validation_and_actions():
    entry = java_block(PROFILE_GIFTS, "private void openEnterNameAlert(")
    assert "final int MAX_LENGTH = 12" in entry
    assert "s.delete(MAX_LENGTH, s.length())" in entry
    assert "MAX_LENGTH - text.length()" in entry
    assert "openMaterialCollectionName(editText, editing, MAX_LENGTH, whenDone, currentFocus)" in entry
    assert "builder.setPositiveButton" in entry  # legacy UI retained for non-Material mode
    material = java_block(PROFILE_GIFTS, "private void openMaterialCollectionName(")
    for expected in (
        "ExpressiveActionSheet(context, resourcesProvider",
        "R.string.Gift2NewCollectionTitle", "R.string.Gift2EditCollectionNameTitle",
        "R.string.Gift2NewCollectionText", "R.string.Gift2NewCollectionHint",
        "editText.setDrawLine(false)", "field.setStroke", "sheet.prioritizeContentScrolling()",
        "addConfirmationButtons(getString(R.string.Cancel)", "R.string.Create : R.string.Edit",
        "text.isEmpty() || text.length() > maxLength", "submitted[0]",
        "!collections.isMine()", "getClientUserId() != sender", "whenDone.run(text)",
        "EditorInfo.IME_ACTION_DONE", "confirm.performClick()", "sheet.dismiss()",
        "AndroidUtilities.hideKeyboard(editText)", "AndroidUtilities.showKeyboard(editText)",
    ):
        assert expected in material, expected
    assert material.count("whenDone.run(text)") == 1


def test_collection_name_hint_uses_same_insets_as_typed_text():
    material = java_block(PROFILE_GIFTS, "private void openMaterialCollectionName(")
    assert 'editText.setHintText("")' in material
    assert 'editText.setHint(getString(R.string.Gift2NewCollectionHint))' in material
    assert 'editText.setHintTextColor(colors.secondary)' in material
    assert 'editText.setGravity(Gravity.START | Gravity.CENTER_VERTICAL)' in material
    assert material.index('editText.setBackground(field)') < material.index('editText.setPadding(dp(16), dp(12), dp(42), dp(12))')
