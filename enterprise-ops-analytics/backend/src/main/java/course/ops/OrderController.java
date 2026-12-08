package course.ops;

import course.ops.Orders.*;
import course.ops.SessionAccess.Actor;
import jakarta.validation.Valid;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api")
class OrderController {
    private final OrderService service;

    OrderController(OrderService service) {
        this.service = service;
    }

    @GetMapping("/orders")
    Api.Reply list(@RequestAttribute(SessionAccess.ACTOR) Actor actor, @ModelAttribute Filter filter,
                   @RequestParam(defaultValue="1") int page, @RequestParam(defaultValue="10") int pageSize) {
        return Api.Reply.ok(service.list(actor,filter,Api.Paging.of(page,pageSize)));
    }

    @GetMapping("/orders/{id}")
    Api.Reply one(@RequestAttribute(SessionAccess.ACTOR) Actor actor, @PathVariable long id) {
        return Api.Reply.ok(service.detail(actor,id));
    }

    @PostMapping("/orders")
    Api.Reply create(@RequestAttribute(SessionAccess.ACTOR) Actor actor, @RequestBody @Valid Create input) {
        return Api.Reply.ok(service.create(actor,input));
    }

    @SessionAccess.ManagerOrOwner
    @PutMapping("/orders/{id}")
    Api.Reply update(@RequestAttribute(SessionAccess.ACTOR) Actor actor, @PathVariable long id,
                     @RequestBody @Valid Update input) {
        return Api.Reply.ok(service.update(actor,id,input));
    }

    /** 已完成 / 未完成 / 待返回 / 无效 四态流转，必须填写原因。 */
    @SessionAccess.ManagerOrOwner
    @PostMapping("/orders/{id}/status")
    Api.Reply changeStatus(@RequestAttribute(SessionAccess.ACTOR) Actor actor, @PathVariable long id,
                           @RequestBody @Valid StatusChange input) {
        return Api.Reply.ok(service.changeStatus(actor,id,input.expectedVersion(),input.reason(),input.status()));
    }

    @SessionAccess.ManagerOrOwner
    @PostMapping("/orders/{id}/void")
    Api.Reply voidOrder(@RequestAttribute(SessionAccess.ACTOR) Actor actor, @PathVariable long id,
                        @RequestBody @Valid Change input) {
        return Api.Reply.ok(service.changeStatus(actor,id,input.expectedVersion(),input.reason(),Status.VOID));
    }

    @SessionAccess.ManagerOrOwner
    @PostMapping("/orders/{id}/unvoid")
    Api.Reply unvoidOrder(@RequestAttribute(SessionAccess.ACTOR) Actor actor, @PathVariable long id,
                          @RequestBody @Valid Change input) {
        return Api.Reply.ok(service.changeStatus(actor,id,input.expectedVersion(),input.reason(),Status.COMPLETED));
    }

    @GetMapping("/stats/overview")
    Api.Reply statistics(@RequestAttribute(SessionAccess.ACTOR) Actor actor, @ModelAttribute Filter filter) {
        return Api.Reply.ok(service.overview(actor,filter));
    }

    @PostMapping("/orders/export")
    ResponseEntity<byte[]> export(@RequestAttribute(SessionAccess.ACTOR) Actor actor,
                                  @RequestBody(required=false) Filter filter) {
        Filter scope = filter == null ? new Filter(null,null,null,null,null,null,null,null) : filter;
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,ContentDisposition.attachment()
                        .filename("销售订单.xlsx",StandardCharsets.UTF_8).build().toString())
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(service.export(actor,scope));
    }

    @GetMapping("/orders/import-template")
    ResponseEntity<byte[]> template() {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,ContentDisposition.attachment()
                        .filename("订单导入模板.xlsx",StandardCharsets.UTF_8).build().toString())
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(service.importTemplate());
    }

    @PostMapping("/orders/import")
    Api.Reply importOrders(@RequestAttribute(SessionAccess.ACTOR) Actor actor,
                           @RequestParam("file") MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) {
            throw Api.invalid("请选择要导入的 .xlsx 文件");
        }
        return Api.Reply.ok(service.importOrders(actor, file.getBytes()));
    }
}