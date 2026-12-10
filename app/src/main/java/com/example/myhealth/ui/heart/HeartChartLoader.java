package com.example.myhealth.ui.heart;

import android.content.Context;
import com.example.myhealth.network.ApiService;
import com.example.myhealth.ui.charts.ChartDateRange;
import java.time.ZoneId;
import java.util.*;
import java.util.function.Consumer;
import retrofit2.*;

/** Read all relevant pages before applying exact local calendar dates. */
final class HeartChartLoader {
    private final Context context;
    private final ApiService api;
    private Call<HeartParameterListResponse> request;
    private int generation;
    HeartChartLoader(Context context, ApiService api) { this.context=context.getApplicationContext();this.api=api; }
    void cancel() { generation++;if(request!=null)request.cancel();request=null; }
    void load(ChartDateRange range, Consumer<List<HeartParameterDto>> success, Runnable failed) {
        cancel();
        String token=context.getSharedPreferences("MyHealthPrefs",0).getString("auth_token",null);
        if(token==null){failed.run();return;}
        page(generation,"Bearer "+token,range,1,new ArrayList<>(),success,failed);
    }
    private void page(int id,String auth,ChartDateRange range,int page,List<HeartParameterDto> rows,
                      Consumer<List<HeartParameterDto>> success,Runnable failed) {
        request=api.getHeartParametersPage(auth,range.datetimeFrom(),range.datetimeTo(),page,100);
        request.enqueue(new Callback<HeartParameterListResponse>() {
            @Override public void onResponse(Call<HeartParameterListResponse> call,Response<HeartParameterListResponse> response) {
                if(id!=generation)return;
                HeartParameterListResponse body=response.body();
                if(!response.isSuccessful()||body==null||body.member==null){failed.run();return;}
                rows.addAll(body.member);
                if(rows.size()<body.totalItems){
                    if(body.member.isEmpty()||page>=100){failed.run();return;}
                    page(id,auth,range,page+1,rows,success,failed);return;
                }
                try {
                    rows.removeIf(row -> !range.contains(row.datetime,ZoneId.systemDefault()));
                    success.accept(rows);
                } catch(java.time.DateTimeException|IllegalArgumentException error){failed.run();}
            }
            @Override public void onFailure(Call<HeartParameterListResponse> call,Throwable error) {
                if(id==generation&&!call.isCanceled())failed.run();
            }
        });
    }
}
