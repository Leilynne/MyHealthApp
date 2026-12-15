package com.example.myhealth.ui.heart

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.myhealth.R
import com.example.myhealth.network.ApiClient
import com.example.myhealth.time.ApiDateTime
import com.example.myhealth.ui.common.RecordDeletion
import com.example.myhealth.ui.export.DiaryExportControl
import com.example.myhealth.ui.paging.PagedCollection
import com.example.myhealth.ui.paging.PagingBar

class HeartDiaryFragment : Fragment() {
    private val exportControl = DiaryExportControl(this, true)
    private val deletion = RecordDeletion(this)
    private var pages: PagedCollection<HeartParameterDto>? = null
    private lateinit var adapter: HeartDiaryAdapter
    private val rows = ArrayList<HeartParameterDto>()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        val root = inflater.inflate(R.layout.fragment_heart_diary, container, false)
        val list = root.findViewById<RecyclerView>(R.id.heartDiaryRecyclerView)
        list.layoutManager = LinearLayoutManager(requireContext())
        adapter = HeartDiaryAdapter(rows, ::deleteMeasurement, deletion::pending)
        list.adapter = adapter
        exportControl.attach(root, R.id.exportPdfButton, state, ::loadDiary)
        val bar = PagingBar.below(list)
        pages = PagedCollection("heart-parameters", HeartParameterDto::class.java) { result ->
            rows.clear()
            rows.addAll(result.rows)
            adapter.notifyDataSetChanged()
            bar.render(result)
            list.scrollToPosition(0)
        }
        bar.bind(pages)
        loadDiary()
        return root
    }

    private fun loadDiary() {
        adapter.setZone(exportControl.zone())
        pages?.reset(exportControl.filters())
    }

    private fun deleteMeasurement(item: HeartParameterDto) {
        val label = ApiDateTime.format(item.datetime, "dd.MM.yyyy HH:mm", exportControl.zone()) +
            " · ${item.systola}/${item.diastola} · ${item.heartbeat}"
        deletion.confirm(item.id, label,
            { ApiClient.getApiService().deleteHeartParameter(item.id) },
            { pages?.refresh() }, { adapter.notifyDataSetChanged() })
    }

    override fun onViewCreated(view: View, state: Bundle?) {
        super.onViewCreated(view, state)
        exportControl.observe()
    }

    override fun onSaveInstanceState(state: Bundle) {
        super.onSaveInstanceState(state)
        exportControl.save(state)
    }

    override fun onDestroyView() {
        pages?.cancel()
        pages = null
        deletion.cancel()
        exportControl.destroyView()
        super.onDestroyView()
    }
}
