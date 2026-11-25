package com.fixops.member.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriComponentsBuilder;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.*;

@Component
public class KaptClient {
    private final String key;
    private final HttpClient client=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private static final String BASE="https://apis.data.go.kr/1613000/";
    public KaptClient(@Value("${fixops.kapt.service-key:}") String key){this.key=key;}
    public record Complex(String kaptCode,String kaptName,String roadAddress){}
    public record Search(List<Complex> items,int page,int totalCount){}
    private ResponseStatusException unavailable(){return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"DEPENDENCY_UNAVAILABLE");}
    private ResponseStatusException invalid(){return new ResponseStatusException(HttpStatus.BAD_REQUEST,"INVALID_INPUT");}
    private String value(Element e,String name){
        var nodes=e.getElementsByTagName(name);
        return nodes.getLength()==0?"":nodes.item(0).getTextContent().trim();
    }
    private Document call(String path,Map<String,String> params){
        if(key.isBlank())throw unavailable();
        try{
            var uri=UriComponentsBuilder.fromUriString(BASE+path).queryParam("serviceKey","{serviceKey}").queryParam("dataType","XML");
            var values=new HashMap<String,String>();values.put("serviceKey",key);
            params.forEach((k,v)->{uri.queryParam(k,"{"+k+"}");values.put(k,v);});
            var request=HttpRequest.newBuilder(uri.encode().buildAndExpand(values).toUri()).timeout(Duration.ofSeconds(4)).GET().build();
            var response=client.send(request,HttpResponse.BodyHandlers.ofInputStream());
            try(var stream=response.body()){
                if(response.statusCode()!=200)throw unavailable();
                byte[] bytes=stream.readNBytes(2*1024*1024+1);
                if(bytes.length>2*1024*1024)throw unavailable();
                var factory=DocumentBuilderFactory.newInstance();
                factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl",true);
                factory.setFeature("http://xml.org/sax/features/external-general-entities",false);
                factory.setFeature("http://xml.org/sax/features/external-parameter-entities",false);
                factory.setAttribute(javax.xml.XMLConstants.ACCESS_EXTERNAL_DTD,"");
                factory.setAttribute(javax.xml.XMLConstants.ACCESS_EXTERNAL_SCHEMA,"");
                var doc=factory.newDocumentBuilder().parse(new java.io.ByteArrayInputStream(bytes));
                String code=value(doc.getDocumentElement(),"resultCode");
                if(!Set.of("00","0000","0").contains(code))throw unavailable();
                return doc;
            }
        }catch(InterruptedException ex){Thread.currentThread().interrupt();throw unavailable();}
        catch(Exception ex){throw unavailable();}
    }
    public Search search(String region,String q,int page,int size){
        if(region==null||!region.matches("[0-9]{2}|[0-9]{5}|[0-9]{10}")||page<1||size<1||size>100||q.length()>100)throw invalid();
        String operation=switch(region.length()){case 2->"getSidoAptList4";case 5->"getSigunguAptList4";default->"getLegaldongAptList4";};
        String param=switch(region.length()){case 2->"sidoCode";case 5->"sigunguCode";default->"bjdCode";};
        var doc=call("AptListService4/"+operation,Map.of(param,region,"pageNo",Integer.toString(page),"numOfRows",Integer.toString(size)));
        var items=doc.getElementsByTagName("item");var list=new ArrayList<Complex>();
        for(int i=0;i<items.getLength();i++){
            var item=(Element)items.item(i);String code=value(item,"kaptCode"),name=value(item,"kaptName");
            if(!code.isBlank()&&!name.isBlank()&&name.toLowerCase(Locale.ROOT).contains(q.toLowerCase(Locale.ROOT)))list.add(new Complex(code,name,value(item,"doroJuso")));
        }
        try{return new Search(List.copyOf(list),page,Integer.parseInt(value(doc.getDocumentElement(),"totalCount")));}
        catch(NumberFormatException ex){throw unavailable();}
    }
    public Optional<Complex> detail(String code){
        if(code==null||!code.matches("A[0-9]{1,39}"))throw invalid();
        var doc=call("AptBasisInfoServiceV5/getAphusBassInfoV5",Map.of("kaptCode",code));
        var items=doc.getElementsByTagName("item");
        if(items.getLength()==0)return Optional.empty();
        if(items.getLength()!=1)throw unavailable();
        var item=(Element)items.item(0);String actual=value(item,"kaptCode");
        if(actual.isBlank())return Optional.empty();
        String name=value(item,"kaptName"),address=value(item,"doroJuso");
        if(!code.equals(actual)||name.isBlank()||name.length()>200||address.length()>500)throw unavailable();
        if(address.isBlank())return Optional.empty();
        return Optional.of(new Complex(actual,name,address));
    }
}
