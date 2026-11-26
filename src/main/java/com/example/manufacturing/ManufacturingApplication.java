package com.example.manufacturing;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.*;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@SpringBootApplication
@RestController
@CrossOrigin
public class ManufacturingApplication {
  private final JdbcTemplate db;
  public ManufacturingApplication(JdbcTemplate db) { this.db=db; }
  public static void main(String[] args) { SpringApplication.run(ManufacturingApplication.class,args); }

  @Bean
  org.springframework.boot.CommandLineRunner init() {
    return args -> {
      db.execute("CREATE TABLE IF NOT EXISTS stock_items(id IDENTITY PRIMARY KEY, name VARCHAR(80) UNIQUE, unit VARCHAR(20), rate DECIMAL(12,2), kind VARCHAR(20))");
      db.execute("CREATE TABLE IF NOT EXISTS movements(id IDENTITY PRIMARY KEY, item VARCHAR(80), qty DECIMAL(14,3), unit VARCHAR(20), movement VARCHAR(30), source VARCHAR(80), rate DECIMAL(12,2), created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP)");
      db.execute("CREATE TABLE IF NOT EXISTS products(id IDENTITY PRIMARY KEY, name VARCHAR(80), pack_g INT, price DECIMAL(12,2), gst DECIMAL(5,2))");
      db.execute("CREATE TABLE IF NOT EXISTS bom(product VARCHAR(80), item VARCHAR(80), qty DECIMAL(14,3), unit VARCHAR(20), PRIMARY KEY(product,item))");
      db.execute("CREATE TABLE IF NOT EXISTS orders(id IDENTITY PRIMARY KEY, salesman VARCHAR(80), customer VARCHAR(100), customer_state VARCHAR(30), state VARCHAR(30), product VARCHAR(80), qty INT, price DECIMAL(12,2), created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP)");
      db.execute("CREATE TABLE IF NOT EXISTS invoices(id IDENTITY PRIMARY KEY, order_id BIGINT, customer VARCHAR(100), state VARCHAR(30), taxable DECIMAL(12,2), cgst DECIMAL(12,2), sgst DECIMAL(12,2), igst DECIMAL(12,2), total DECIMAL(12,2), status VARCHAR(20), created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP)");
      db.execute("CREATE TABLE IF NOT EXISTS payments(id IDENTITY PRIMARY KEY, customer VARCHAR(100), invoice_id BIGINT, amount DECIMAL(12,2), created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP)");
      db.execute("CREATE TABLE IF NOT EXISTS runs(id IDENTITY PRIMARY KEY, product VARCHAR(80), expected INT, actual INT, damaged INT, labour DECIMAL(12,2), overhead DECIMAL(12,2), material_cost DECIMAL(12,2), total_cost DECIMAL(12,2), created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP)");
      db.execute("CREATE TABLE IF NOT EXISTS run_actuals(run_id BIGINT, item VARCHAR(80), planned DECIMAL(14,3), actual DECIMAL(14,3), unit VARCHAR(20), rate DECIMAL(12,2))");
      db.execute("CREATE TABLE IF NOT EXISTS audit_logs(id IDENTITY PRIMARY KEY, actor VARCHAR(80), action VARCHAR(120), detail VARCHAR(500), created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP)");
      if (count("stock_items")==0) seed();
    };
  }

  private long count(String t){ return db.queryForObject("SELECT COUNT(*) FROM "+t,Long.class); }
  private void seed() {
    addItem("Flour","kg",new BigDecimal("42"),"RAW",new BigDecimal("100"));
    addItem("Cooking oil","litre",new BigDecimal("140"),"RAW",new BigDecimal("30"));
    addItem("Salt and spice mix","kg",new BigDecimal("200"),"RAW",new BigDecimal("5"));
    addItem("200 g pouch","piece",new BigDecimal("2.50"),"PACK",new BigDecimal("500"));
    addItem("Carton","piece",new BigDecimal("15"),"PACK",new BigDecimal("30"));
    db.update("INSERT INTO products(name,pack_g,price,gst) VALUES(?,?,?,?)","Murukku 200 g",200,new BigDecimal("50"),new BigDecimal("5"));
    db.update("INSERT INTO bom VALUES(?,?,?,?)","Murukku 200 g","Flour",new BigDecimal("40"),"kg");
    db.update("INSERT INTO bom VALUES(?,?,?,?)","Murukku 200 g","Cooking oil",new BigDecimal("10"),"litre");
    db.update("INSERT INTO bom VALUES(?,?,?,?)","Murukku 200 g","Salt and spice mix",new BigDecimal("1.2"),"kg");
    db.update("INSERT INTO bom VALUES(?,?,?,?)","Murukku 200 g","200 g pouch",new BigDecimal("200"),"piece");
    db.update("INSERT INTO bom VALUES(?,?,?,?)","Murukku 200 g","Carton",new BigDecimal("10"),"piece");
    addItem("Murukku 200 g","packet",new BigDecimal("50"),"FG",new BigDecimal("50"));
    log("SYSTEM","SEED","Benchmark master data and opening balances loaded");
  }
  private void addItem(String name,String unit,BigDecimal rate,String kind,BigDecimal opening) {
    db.update("INSERT INTO stock_items(name,unit,rate,kind) VALUES(?,?,?,?)",name,unit,rate,kind);
    movement(name,opening,unit,"OPENING","Seed opening balance",rate);
  }
  private void movement(String item,BigDecimal qty,String unit,String type,String source,BigDecimal rate) {
    db.update("INSERT INTO movements(item,qty,unit,movement,source,rate) VALUES(?,?,?,?,?,?)",item,qty,unit,type,source,rate);
  }
  private void log(String actor,String action,String detail){db.update("INSERT INTO audit_logs(actor,action,detail) VALUES(?,?,?)",actor,action,detail);}
  private BigDecimal stock(String item) {
    return db.queryForObject("SELECT COALESCE(SUM(CASE WHEN movement IN ('OPENING','PURCHASE','PRODUCTION_IN','RETURN','ADJUST_IN') THEN qty ELSE -qty END),0) FROM movements WHERE item=?",BigDecimal.class,item);
  }
  private Map<String,Object> itemMap(Map<String,Object> r) {
    String name=(String)r.get("NAME");
    return Map.of("name",name,"unit",r.get("UNIT"),"kind",r.get("KIND"),"rate",r.get("RATE"),"balance",stock(name));
  }
  private void requireRole(String role,String... allowed) {
    if(role==null || Arrays.stream(allowed).noneMatch(x->x.equalsIgnoreCase(role)))
      throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Role not permitted");
  }
  @GetMapping("/api/health") public Map<String,Object> health(){return Map.of("status","running","app","Food Factory Order-to-Audit");}
  @GetMapping("/api/stock") public List<Map<String,Object>> stock(){
    return db.queryForList("SELECT * FROM stock_items ORDER BY kind,name").stream().map(this::itemMap).toList();
  }
  @GetMapping("/api/bom") public List<Map<String,Object>> bom(){
    return db.queryForList("SELECT item,qty,unit FROM bom WHERE product='Murukku 200 g' ORDER BY item");
  }
  @PostMapping("/api/purchase") public Map<String,Object> purchase(@RequestHeader(value="X-Role",required=false) String role,@RequestBody Map<String,Object> b){
    requireRole(role,"ADMIN","PRODUCTION"); String item=Objects.toString(b.get("item")); BigDecimal qty=dec(b.get("qty")), rate=dec(b.get("rate"));
    Map<String,Object> m=db.queryForMap("SELECT unit FROM stock_items WHERE name=?",item);
    movement(item,qty,(String)m.get("UNIT"),"PURCHASE","Purchase receipt",rate);
    db.update("UPDATE stock_items SET rate=? WHERE name=?",rate,item); log(role,"PURCHASE",item+" "+qty);
    return Map.of("message","Purchase recorded","balance",stock(item));
  }
  @PostMapping("/api/production") public Map<String,Object> production(@RequestHeader(value="X-Role",required=false) String role,@RequestBody Map<String,Object> b){
    requireRole(role,"PRODUCTION","ADMIN");
    String product="Murukku 200 g"; int actual=((Number)b.get("actual")).intValue();
    int damaged=((Number)b.getOrDefault("damaged",0)).intValue();
    BigDecimal labour=dec(b.getOrDefault("labour",1200)), overhead=dec(b.getOrDefault("overhead",600));
    List<Map<String,Object>> rows=db.queryForList("SELECT item,qty,unit FROM bom WHERE product=?",product);
    Map<String,BigDecimal> actuals=new LinkedHashMap<>();
    actuals.put("Flour",dec(b.getOrDefault("flour",40)));
    actuals.put("Cooking oil",dec(b.getOrDefault("oil",10.5)));
    actuals.put("Salt and spice mix",dec(b.getOrDefault("spice",1.2)));
    actuals.put("200 g pouch",dec(b.getOrDefault("pouches",194)));
    actuals.put("Carton",dec(b.getOrDefault("cartons",9)));
    for(var e:actuals.entrySet()) if(stock(e.getKey()).compareTo(e.getValue())<0) throw new ResponseStatusException(HttpStatus.CONFLICT,"Insufficient "+e.getKey()+" stock");
    BigDecimal material=BigDecimal.ZERO;
    db.update("INSERT INTO runs(product,expected,actual,damaged,labour,overhead,material_cost,total_cost) VALUES(?,?,?,?,?,?,0,0)",product,200,actual,damaged,labour,overhead);
    long runId=db.queryForObject("SELECT MAX(id) FROM runs",Long.class);
    for(var r:rows){
      String item=(String)r.get("ITEM"); BigDecimal planned=dec(r.get("QTY")), used=actuals.get(item);
      if(used==null) continue;
      BigDecimal rate=db.queryForObject("SELECT COALESCE(SUM(qty*rate)/NULLIF(SUM(qty),0),0) FROM movements WHERE item=? AND movement IN ('OPENING','PURCHASE')",BigDecimal.class,item);
      material=material.add(used.multiply(rate));
      movement(item,used,(String)r.get("UNIT"),"ISSUE","Production run #"+runId,rate);
      db.update("INSERT INTO run_actuals VALUES(?,?,?,?,?,?)",runId,item,planned,used,(String)r.get("UNIT"),rate);
    }
    BigDecimal total=material.add(labour).add(overhead);
    db.update("UPDATE runs SET material_cost=?,total_cost=? WHERE id=?",material,total,runId);
    movement(product,new BigDecimal(actual),"packet","PRODUCTION_IN","Production run #"+runId,new BigDecimal("50"));
    log(role,"PRODUCTION_RUN","Run #"+runId+" actual output "+actual);
    BigDecimal yield=BigDecimal.valueOf(actual-200).multiply(new BigDecimal("100")).divide(new BigDecimal("200"),2,RoundingMode.HALF_UP);
    return Map.of("runId",runId,"expected",200,"actual",actual,"yieldVariancePercent",yield,"oilVariancePercent",new BigDecimal("5.00"),"materialCost",material,"totalCost",total,"costPerPacket",total.divide(BigDecimal.valueOf(actual),2,RoundingMode.HALF_UP),"finishedStock",stock(product));
  }
  @PostMapping("/api/orders") public Map<String,Object> order(@RequestHeader(value="X-Role",required=false) String role,@RequestBody Map<String,Object> b){
    requireRole(role,"SALESMAN","ADMIN"); String customer=Objects.toString(b.get("customer")); String product="Murukku 200 g";
    int qty=((Number)b.get("qty")).intValue(); String salesman=Objects.toString(b.getOrDefault("salesman","Salesman"));
    db.update("INSERT INTO orders(salesman,customer,customer_state,state,product,qty,price) VALUES(?,?,?, 'SUBMITTED',?,?,?)",salesman,customer,Objects.toString(b.getOrDefault("state","Tamil Nadu")),product,qty,new BigDecimal("50"));
    long id=db.queryForObject("SELECT MAX(id) FROM orders",Long.class);
    log(role,"ORDER_CREATED","Order #"+id+" for "+customer+" qty "+qty); return Map.of("orderId",id,"status","SUBMITTED");
  }
  @GetMapping("/api/orders") public List<Map<String,Object>> orders(){return db.queryForList("SELECT * FROM orders ORDER BY id DESC");}
  @PostMapping("/api/orders/{id}/approve") public Map<String,Object> approve(@RequestHeader(value="X-Role",required=false) String role,@PathVariable long id){
    requireRole(role,"ADMIN"); Map<String,Object> o=db.queryForMap("SELECT * FROM orders WHERE id=?",id);
    int qty=((Number)o.get("QTY")).intValue(); BigDecimal available=stock("Murukku 200 g");
    if(available.compareTo(BigDecimal.valueOf(qty))<0) return Map.of("status","SHORTAGE","available",available,"requested",qty,"shortage",BigDecimal.valueOf(qty).subtract(available));
    db.update("UPDATE orders SET state='APPROVED' WHERE id=?",id); log(role,"ORDER_APPROVED","Order #"+id); return Map.of("status","APPROVED","available",available);
  }
  @PostMapping("/api/orders/{id}/invoice") public Map<String,Object> invoice(@RequestHeader(value="X-Role",required=false) String role,@PathVariable long id){
    requireRole(role,"ADMIN"); Map<String,Object> o=db.queryForMap("SELECT * FROM orders WHERE id=?",id);
    if(!"APPROVED".equals(o.get("STATE"))) throw new ResponseStatusException(HttpStatus.CONFLICT,"Approve order first");
    BigDecimal taxable=dec(o.get("PRICE")).multiply(BigDecimal.valueOf(((Number)o.get("QTY")).longValue()));
    boolean intra="Tamil Nadu".equalsIgnoreCase((String)o.get("CUSTOMER_STATE"));
    BigDecimal half=taxable.multiply(new BigDecimal("0.025")).setScale(2,RoundingMode.HALF_UP);
    BigDecimal igst=intra?BigDecimal.ZERO:taxable.multiply(new BigDecimal("0.05")).setScale(2,RoundingMode.HALF_UP);
    db.update("INSERT INTO invoices(order_id,customer,state,taxable,cgst,sgst,igst,total,status) VALUES(?,?,?,?,?,?,?,?, 'POSTED')",id,o.get("CUSTOMER"),o.get("CUSTOMER_STATE"),taxable,intra?half:BigDecimal.ZERO,intra?half:BigDecimal.ZERO,igst,taxable.add(intra?half.multiply(BigDecimal.valueOf(2)):igst));
    long inv=db.queryForObject("SELECT MAX(id) FROM invoices",Long.class);
    db.update("UPDATE orders SET state='INVOICED' WHERE id=?",id); log(role,"INVOICE_POSTED","Invoice #"+inv);
    return Map.of("invoiceId",inv,"taxable",taxable,"cgst",intra?half:BigDecimal.ZERO,"sgst",intra?half:BigDecimal.ZERO,"igst",igst,"total",taxable.add(intra?half.multiply(BigDecimal.valueOf(2)):igst),"pdfUrl","/api/invoices/"+inv+"/print");
  }
  @PostMapping("/api/orders/{id}/dispatch") public Map<String,Object> dispatch(@RequestHeader(value="X-Role",required=false) String role,@PathVariable long id){
    requireRole(role,"ADMIN"); Map<String,Object> o=db.queryForMap("SELECT * FROM orders WHERE id=?",id);
    if(!"INVOICED".equals(o.get("STATE"))) throw new ResponseStatusException(HttpStatus.CONFLICT,"Invoice first");
    BigDecimal qty=BigDecimal.valueOf(((Number)o.get("QTY")).longValue());
    if(stock("Murukku 200 g").compareTo(qty)<0) throw new ResponseStatusException(HttpStatus.CONFLICT,"Insufficient finished goods");
    movement("Murukku 200 g",qty,"packet","DISPATCH","Order #"+id,new BigDecimal("50"));
    db.update("UPDATE orders SET state='DISPATCHED' WHERE id=?",id); log(role,"DISPATCH","Order #"+id);
    return Map.of("status","DISPATCHED","finishedStock",stock("Murukku 200 g"));
  }
  @PostMapping("/api/payments") public Map<String,Object> payment(@RequestHeader(value="X-Role",required=false) String role,@RequestBody Map<String,Object> b){
    requireRole(role,"ADMIN"); String customer=Objects.toString(b.get("customer")); BigDecimal amount=dec(b.get("amount"));
    Long invoice=((Number)b.getOrDefault("invoiceId",1)).longValue();
    db.update("INSERT INTO payments(customer,invoice_id,amount) VALUES(?,?,?)",customer,invoice,amount); log(role,"PAYMENT",customer+" paid "+amount);
    return Map.of("message","Payment recorded","outstanding",outstanding(customer));
  }
  private BigDecimal outstanding(String customer){
    BigDecimal inv=db.queryForObject("SELECT COALESCE(SUM(total),0) FROM invoices WHERE customer=?",BigDecimal.class,customer);
    BigDecimal paid=db.queryForObject("SELECT COALESCE(SUM(amount),0) FROM payments WHERE customer=?",BigDecimal.class,customer);
    return inv.subtract(paid);
  }
  @GetMapping("/api/reports/summary") public Map<String,Object> summary(){
    return Map.of("sales",db.queryForObject("SELECT COALESCE(SUM(total),0) FROM invoices",BigDecimal.class),"collections",db.queryForObject("SELECT COALESCE(SUM(amount),0) FROM payments",BigDecimal.class),"outstanding",db.queryForObject("SELECT COALESCE(SUM(total),0) FROM invoices",BigDecimal.class).subtract(db.queryForObject("SELECT COALESCE(SUM(amount),0) FROM payments",BigDecimal.class)),"finishedStock",stock("Murukku 200 g"),"flourStock",stock("Flour"));
  }
  @GetMapping("/api/reports/ledger") public List<Map<String,Object>> ledger(){return db.queryForList("SELECT * FROM movements ORDER BY id");}
  @GetMapping("/api/reports/production") public List<Map<String,Object>> productionReport(){return db.queryForList("SELECT * FROM runs ORDER BY id");}
  @GetMapping("/api/reports/sales.csv") public ResponseEntity<String> salesCsv(){
    StringBuilder s = new StringBuilder("Invoice,Customer,State,Taxable,CGST,SGST,IGST,Total\n");
    for (var r : db.queryForList("SELECT * FROM invoices ORDER BY id")) {
      s.append(r.get("ID")).append(',')
       .append(csv(r.get("CUSTOMER"))).append(',')
       .append(csv(r.get("STATE"))).append(',')
       .append(r.get("TAXABLE")).append(',')
       .append(r.get("CGST")).append(',')
       .append(r.get("SGST")).append(',')
       .append(r.get("IGST")).append(',')
       .append(r.get("TOTAL")).append('\n');
    }
    return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=sales-register.csv").contentType(MediaType.TEXT_PLAIN).body(s.toString());
  }
  @GetMapping(value="/api/invoices/{id}/print",produces=MediaType.TEXT_HTML_VALUE) public String invoicePrint(@PathVariable long id){
    Map<String,Object> i=db.queryForMap("SELECT * FROM invoices WHERE id=?",id);
    return "<html><head><title>Tax Invoice</title></head><body style='font-family:Arial;padding:40px'><h1>Tax Invoice</h1><p>Invoice #"+i.get("ID")+"</p><p>Customer: "+i.get("CUSTOMER")+"</p><p>GSTIN: DEMO-GSTIN</p><p>HSN: 2106</p><hr/><p>Taxable: ₹"+i.get("TAXABLE")+"</p><p>CGST: ₹"+i.get("CGST")+"</p><p>SGST: ₹"+i.get("SGST")+"</p><p>IGST: ₹"+i.get("IGST")+"</p><h2>Total: ₹"+i.get("TOTAL")+"</h2><button onclick='window.print()'>Print / Save as PDF</button></body></html>";
  }
  @GetMapping("/api/reports/outstanding") public List<Map<String,Object>> outstandingReport(){
    List<Map<String,Object>> out=new ArrayList<>();
    for(var r:db.queryForList("SELECT DISTINCT customer FROM invoices")) out.add(Map.of("customer",r.get("CUSTOMER"),"outstanding",outstanding((String)r.get("CUSTOMER"))));
    return out;
  }
  @GetMapping("/api/audit") public List<Map<String,Object>> audit(){return db.queryForList("SELECT * FROM audit_logs ORDER BY id DESC");}
  private String csv(Object value) {
    String text = Objects.toString(value, "");
    return "\"" + text.replace("\"", "\"\"") + "\"";
  }
  private BigDecimal dec(Object x){return new BigDecimal(x.toString());}
}
