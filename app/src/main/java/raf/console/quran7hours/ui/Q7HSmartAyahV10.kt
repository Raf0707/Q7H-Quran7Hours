package raf.console.quran7hours.ui

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import raf.console.quran7hours.data.InkPoint
import raf.console.quran7hours.data.InkStroke
import raf.console.quran7hours.data.MushafStore

/**
 * Stage 10/11: fail-safe integration layer. Q7M1 is used ONLY for a verified
 * copy of one of the exact four image packs. Stage 11 compensates a measured
 * per-page horizontal/vertical translation relative to original Classic Light.
 * Missing/modified WebPs and corrupt model/calibration blocks still use v7.
 *
 * Manual annotations are never passed here and are never sampled from a
 * screenshot. All existing strokes and notes remain owned by LearningDatabase.
 */
internal object Q7HSmartAyahV10 {
    private const val TAG = "Q7HSmartAyahV10"

    fun includes(context: Context, page: Int, ref: Q7HSmartAyahMarker.Ref): Boolean {
        if (page !in 1..604) return false
        val found = runCatching { Q7HCompactModelAssets.load(context)?.let { it.page(page).findVerse(ref.surah, ref.ayah) != null } }.getOrNull()
        return found ?: Q7HSmartAyahMarker.includes(context, page, ref)
    }

    private fun appRef(verse: Q7HCompactModelV1.Verse, position: Int): Q7HSmartAyahMarker.Ref? {
        val ayah=if (verse.surah!=1) verse.ayah else when (verse.ayah) {
            1 -> return null // basmala is not numbered in the app
            in 2..6 -> verse.ayah-1
            7 -> if (position<=4) 6 else 7
            else -> return null
        }
        return Q7HSmartAyahMarker.Ref(verse.surah,ayah)
    }

    private data class Trusted(val model: Q7HCompactModelV1,
        val page: Q7HCompactModelV1.Page, val mapping: Q7HAyahGeometryMapper.Frame)

    private fun trusted(context: Context, store: MushafStore, variant: MushafStore.Variant,
        bitmap: Bitmap, page: Int): Trusted? {
        val frame=store.imageFrame(bitmap) ?: return null
        val shift=Q7HAyahSourceTrust.calibration(context,variant,page,frame.sourceSha256) ?: return null
        val model=Q7HCompactModelAssets.load(context) ?: return null
        val mapping=Q7HAyahGeometryMapper.Frame(frame.sourceWidth,frame.sourceHeight,
            frame.decodedWidth,frame.decodedHeight,frame.cropLeft,frame.cropTop,
            frame.visibleWidth,frame.visibleHeight,shift.dx,shift.dy)
        if (!mapping.validFor(model)) return null
        val modelPage=runCatching { model.page(page) }.getOrNull() ?: return null
        return Trusted(model,modelPage,mapping)
    }

    /** Model word candidates are provisional; confirm real blank edge columns
     * on the original bitmap before persisting a word mask. */
    fun selectWordCover(context: Context, store: MushafStore, variant: MushafStore.Variant,
        bitmap: Bitmap, page: Int, x: Float, y: Float): InkStroke? {
        val t=trusted(context,store,variant,bitmap,page)
            ?: return Q7HSmartAyahMarker.selectWordCover(context,bitmap,page,x,y)
        val verse=Q7HAyahGeometryMapper.hitTest(t.model,t.page,t.mapping,x,y) ?: return null
        val candidates=t.page.wordsFor(verse).mapNotNull { word ->
            val b=word.candidateBounds ?: return@mapNotNull null
            val rect=Q7HAyahGeometryMapper.rectangle(t.model,b,t.mapping) ?: return@mapNotNull null
            if (x>rect.left && x<rect.right && y>=rect.top && y<=rect.bottom) word to rect else null
        }
        val match=candidates.singleOrNull()
        if (match!=null) {
            val (word,rect)=match
            val ref=appRef(verse,word.position) ?: return null
            val allowed=verse.segments.filter { it.line==word.line }.mapNotNull {
                Q7HAyahGeometryMapper.rectangle(t.model,it.bounds,t.mapping)
            }.singleOrNull { x in it.left..it.right && y in it.top..it.bottom }
            if (word.reliability==Q7HCompactModelV1.WordReliability.ESTIMATED) {
                // Prefer the independent QPC calibration for estimated boxes.
                Q7HSmartAyahMarker.selectWordCover(context,bitmap,page,x,y,ref,word.position)?.let { return it }
            }
            if (allowed!=null && (rect.left+rect.right)/2f in allowed.left..allowed.right &&
                rect.centerY in allowed.top..allowed.bottom) {
                val bounds=Q7HAyahGeometryMapper.Rect(maxOf(rect.left,allowed.left),allowed.top,
                    minOf(rect.right,allowed.right),allowed.bottom)
                // Even an estimated candidate must have BOTH edges independently
                // confirmed as blank columns on the clean physical page.
                val result=Q7HSmartAyahMarker.wordCoverStroke(bitmap,bounds,allowed,x,y,
                    Q7HSmartCover.wordTag(ref.surah,ref.ayah,page,word.position))
                if (result!=null) return result
            }
            if (word.reliability==Q7HCompactModelV1.WordReliability.ESTIMATED) return null
            return Q7HSmartAyahMarker.selectWordCover(context,bitmap,page,x,y,ref,word.position)
        }
        // Fallback for missing candidates, but never cross the selected verse.
        val ref=if (verse.surah==1 && verse.ayah==7) return null else appRef(verse,1) ?: return null
        return Q7HSmartAyahMarker.selectWordCover(context,bitmap,page,x,y,ref)
    }

    /** Same ayah geometry as the smart marker, with Hanafi al-Fatihah numbering
     * for this tool. On a shared line the 6/7 cut needs a verified word gap. */
    fun selectAyahCover(context: Context, store: MushafStore, variant: MushafStore.Variant,
        bitmap: Bitmap, page: Int, x: Float, y: Float,
        requested: Q7HSmartAyahMarker.Ref? = null): Q7HSmartAyahMarker.Selection? {
        val selection=if (page!=1) select(context,store,variant,bitmap,page,x,y,0L,requested)
        else {
            val t=trusted(context,store,variant,bitmap,page)
            if (t==null) Q7HSmartAyahMarker.select(context,bitmap,page,x,y,0L,requested)
            else {
                val verse=if (requested!=null) t.page.findVerse(1,if (requested.ayah>=6) 7 else requested.ayah+1)
                    else Q7HAyahGeometryMapper.hitTest(t.model,t.page,t.mapping,x,y)
                if (verse==null || verse.ayah==1) return null
                val rects=Q7HAyahGeometryMapper.rectangles(t.model,verse,t.mapping)
                if (rects.size!=verse.segments.size) return null
                val ref: Q7HSmartAyahMarker.Ref
                val parts: List<Q7HAyahGeometryMapper.Rect>
                if (verse.ayah!=7) {
                    ref=appRef(verse,1) ?: return null
                    parts=rects
                } else {
                    val words=t.page.wordsFor(verse)
                    val fourth=words.singleOrNull { it.position==4 } ?: return null
                    val fifth=words.singleOrNull { it.position==5 } ?: return null
                    val a=fourth.candidateBounds ?: return null
                    val b=fifth.candidateBounds ?: return null
                    val boundary=(a.left+b.right)/2
                    if (fourth.line!=fifth.line) return null
                    val idx=verse.segments.indexOfFirst { it.line==fourth.line }
                    if (idx<0) return null
                    val segment=verse.segments[idx].bounds
                    if (boundary<=segment.left || boundary>=segment.right) return null
                    val right=Q7HAyahGeometryMapper.rectangle(t.model,segment.copy(left=boundary),t.mapping) ?: return null
                    val left=Q7HAyahGeometryMapper.rectangle(t.model,segment.copy(right=boundary),t.mapping) ?: return null
                    val number=requested?.ayah ?: if (rects.take(idx).any { x in it.left..it.right && y in it.top..it.bottom } ||
                        (x>right.left && x<=right.right && y in right.top..right.bottom)) 6 else 7
                    ref=Q7HSmartAyahMarker.Ref(1,number)
                    val cut=Q7HSmartAyahMarker.verifiedCoverCut(bitmap,rects[idx],right.left)
                        ?: return Q7HSmartAyahMarker.select(context,bitmap,page,x,y,0L,requested)
                            ?.let { coverSelection(it,page) }
                    val safe=if (number==6) right.copy(left=cut) else left.copy(right=cut)
                    parts=if (number==6) rects.take(idx)+safe else listOf(safe)+rects.drop(idx+1)
                }
                if (parts.isEmpty()) return null
                Q7HSmartAyahMarker.Selection(ref,parts.map { r ->
                    InkStroke("smart_marker",0L,r.strokeWidth(t.mapping),listOf(
                        InkPoint(r.left,r.centerY),InkPoint(r.right,r.centerY)))
                })
            }
        } ?: return null
        return coverSelection(selection,page)
    }

    private fun coverSelection(selection: Q7HSmartAyahMarker.Selection, page: Int) =
        selection.copy(strokes=selection.strokes.map { it.copy(tool=Q7HSmartCover.TOOL,
            color=0L,text=Q7HSmartCover.ayahTag(selection.ref.surah,selection.ref.ayah,page)) })

    fun select(
        context: Context,
        store: MushafStore,
        variant: MushafStore.Variant,
        bitmap: Bitmap,
        page: Int,
        x: Float, y: Float, color: Long,
        requested: Q7HSmartAyahMarker.Ref? = null,
    ): Q7HSmartAyahMarker.Selection? {
        fun v7() = Q7HSmartAyahMarker.select(context, bitmap, page, x, y, color, requested)
        if (page !in 1..604 || !x.isFinite() || !y.isFinite()) return null
        val frame = store.imageFrame(bitmap) ?: return v7()
        val shift = Q7HAyahSourceTrust.calibration(context,variant,page,frame.sourceSha256)
            ?: return v7()
        val model = Q7HCompactModelAssets.load(context) ?: return v7()
        val mapping = Q7HAyahGeometryMapper.Frame(
            frame.sourceWidth,frame.sourceHeight,frame.decodedWidth,frame.decodedHeight,
            frame.cropLeft,frame.cropTop,frame.visibleWidth,frame.visibleHeight,
            shift.dx,shift.dy
        )
        if (!mapping.validFor(model)) return v7()
        val modelPage = try { model.page(page) } catch (error: Exception) {
            Log.w(TAG, "Q7M1 page $page is unavailable; fallback to v7", error)
            return v7()
        }
        // Requested selection is used for a verse crossing into this page.
        // If it's not on this page, do not inadvertently highlight another verse.
        val verse = if (requested != null) modelPage.findVerse(requested.surah, requested.ayah)
            else Q7HAyahGeometryMapper.hitTest(model, modelPage, mapping, x, y)
        if (verse == null) return null
        val rects = Q7HAyahGeometryMapper.rectangles(model, verse, mapping)
        if (rects.isEmpty() || rects.size != verse.segments.size) return v7()
        val tag = "smart:${verse.surah}:${verse.ayah}:$page"
        val strokes = rects.map { rect ->
            InkStroke("smart_marker", color, rect.strokeWidth(mapping),
                listOf(InkPoint(rect.left, rect.centerY), InkPoint(rect.right, rect.centerY)),tag)
        }
        return Q7HSmartAyahMarker.Selection(Q7HSmartAyahMarker.Ref(verse.surah, verse.ayah), strokes)
    }
}
