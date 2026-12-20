# DouVoice

[简体中文](../README.md) | [繁體中文](README.zh-TW.md) | [English](README.en.md) | [Español](README.es.md) | [Tiếng Việt](README.vi.md)

[Tải APK cộng đồng (Releases)](https://github.com/DejaVuGPT/DouVoice/releases) · [Nhật ký thay đổi (tiếng Trung)](../CHANGELOG.md)

<!-- douvoice-v055:start -->
## Có gì mới trong 0.1.55

- **Ứng dụng không còn tự dừng lượt đọc theo một mốc thời lượng cố định.** Bạn tự kết thúc hoặc hủy. Thiết bị, hệ điều hành, bộ nhớ, mạng và dịch vụ nhận dạng vẫn có thể đặt giới hạn. Lượt đọc dài có thể dùng tệp tạm riêng của ứng dụng trong phiên hiện tại, không được tự động thêm vào danh sách bản ghi đã lưu.
- **Ứng dụng không còn đặt thời hạn tổng cố định cho bước chỉnh bằng AI.** Bạn có thể hủy khi đang đợi. Lỗi kết nối, giới hạn dịch vụ, phản hồi bị cắt và hết thời gian chờ từ nhà cung cấp vẫn có thể xảy ra.
- **Nếu bước chỉnh bằng AI thất bại, ứng dụng không tự chèn bản chép lời chưa chỉnh.** Ứng dụng thông báo lỗi. Việc chủ động tắt bước chỉnh để lấy bản chép lời trực tiếp là lựa chọn riêng.
- Nhập liệu bằng giọng nói và bàn phím giọng nói dùng chung mục **Chế độ chỉnh lời**. Khi chỉnh, ứng dụng bỏ lời tục và từ đệm thừa nhưng giữ thái độ, điểm nhấn, phần tự sửa và ý chính. Khi chia đoạn dài, ứng dụng cố gắng giữ phần tự sửa và điều kiện đi kèm trong cùng một đoạn.
- Chỉ khi bạn chọn kiểm tra cập nhật, ứng dụng mới tra cứu [GitHub Releases](https://github.com/DejaVuGPT/DouVoice/releases); không tự tải xuống hay cài đặt.

[Thay đổi từ 0.1.48 đến 0.1.55 (tiếng Trung)](../CHANGELOG.md)
<!-- douvoice-v055:end -->

## Bản Tiêu chuẩn và Plus

**Bản cộng đồng Kotlin 0.1.55** có Tiêu chuẩn và Plus. Bản Tiêu chuẩn dùng để nghe viết và ghi âm cục bộ; Plus thêm OCR khi chạm hai lần để chụp màn hình trên Android 14 trở lên (ARM64). Chọn một bản. Xem các bản tải được tại [Releases](https://github.com/DejaVuGPT/DouVoice/releases).



**Bản Tiêu chuẩn** giữ tính năng nhập giọng nói, chỉnh văn bản bằng AI và ghi âm cục bộ. Bản này không kèm thư viện OCR và không có quyền chụp cửa sổ. **Bản Plus** thêm chức năng chạm đúp để lấy chữ trên thiết bị ARM64 chạy Android 14 trở lên. [Google ML Kit Text Recognition v2](https://developers.google.com/ml-kit/vision/text-recognition/v2/android) nhận dạng chữ Trung và Anh ngay trên máy, có thể xác định khối chữ, dòng và vị trí. DouVoice chỉ hiện chữ để xem và sao chép, không dịch hay chỉnh sửa. Ứng dụng không lưu hoặc tải ảnh chụp lên mạng. Google có thể nhận số liệu sử dụng và hiệu năng theo [điều khoản và quyền riêng tư](https://developers.google.com/ml-kit/terms). Thời gian chờ chỉnh văn bản không còn phụ thuộc vào độ dài bản ghi.

**DouVoice là phương thức nhập liệu bằng giọng nói dùng AI trên Android.** Lập trình viên có thể đọc báo cáo lỗi, các bước kiểm thử và ghi chú kỹ thuật thay vì gõ trên điện thoại. Ứng dụng cũng hữu ích cho ghi chú và trò chuyện hằng ngày.

Ứng dụng ưu tiên tiếng Trung và dùng AI để nhận dạng giọng nói. Chạm nút nổi, nói rồi chèn văn bản vào ô đang nhập. Ứng dụng giữ nguyên bàn phím bạn đang dùng và không tự gửi tin nhắn. Ứng dụng hỗ trợ từ gợi ý khi nhận dạng, sửa thuật ngữ trên thiết bị và tùy chọn chỉnh văn bản qua dịch vụ đám mây.

## Vì sao tôi làm ứng dụng này

Tôi muốn bớt thao tác khi nhắn tin. Chọn ô nhập rồi chạm nút nổi để nói, không cần mở tính năng nhập giọng nói của bàn phím. Văn bản được điền lại vào đúng ô đó dưới dạng bản nháp. Tôi đã thử Wispr Flow và Typeless nhưng thấy phí thuê bao không phù hợp với tần suất sử dụng của mình. Bàn phím WeChat đôi lúc nhận dạng lời tôi chính xác hơn, nhưng tôi thích cách thao tác ngắn hơn. Mã nguồn miễn phí; các dịch vụ đám mây tùy chọn có thể tính phí API.

**Thiết bị đã thử: chỉ một điện thoại Motorola (moto) của Lenovo.** Đã xác nhận chèn được văn bản vào X và WeCom trên điện thoại này. Chưa thử các mẫu máy khác và không bảo đảm tương thích với mọi ứng dụng.

## Biên dịch và quyền riêng tư

Mở dự án trong Android Studio với JDK 17, Android SDK 35 và Gradle 8.11.1. Nút nổi yêu cầu Android 13 trở lên. Bật quyền micrô và dịch vụ hỗ trợ tiếp cận, rồi thử trong ứng dụng ghi chú trước. Nếu dùng dịch vụ đám mây, hãy nhập khóa API của bạn. Dịch vụ nhận dạng nhận âm thanh của lượt đọc hiện tại; dịch vụ chỉnh văn bản nhận văn bản của lượt đó. Mã nguồn công khai không chứa khóa API, mã thông báo, bản ghi âm, nhật ký chẩn đoán hay khóa ký của người phát triển, và không nhập cấu hình riêng.

## Tham khảo thiết kế và lỗi thường gặp

**Echo** là nguồn tham khảo cho chuyển âm thanh thành chữ bằng Qwen ngay trong lúc nói, tách bước chỉnh văn bản tùy chọn và dùng từ gợi ý ở cả hai bước. DouVoice có thể thử lại với âm thanh lượt hiện tại còn trong bộ nhớ sau khi mất kết nối, không lưu bản ghi âm lâu dài. [Thiết kế Echo](https://github.com/robbin/echo/blob/main/docs/design.md)

**Wispr Flow** gợi ý nút nổi trên Android không thay bàn phím, bỏ từ đệm, xử lý lời tự sửa và từ điển cá nhân. DouVoice chỉ điền bản nháp; không học từ chỉnh sửa trong ứng dụng khác và chưa đồng bộ từ điển. [Nút nổi](https://docs.wisprflow.ai/articles/2809924024-Android-Download-%26-Installation-Guide) · [Định dạng và sửa lời](https://docs.wisprflow.ai/articles/5373093536-How-do-I-use-Smart-Formatting-%26-Backtrack)

- Không thấy nút nổi: kiểm tra quyền micrô, hỗ trợ tiếp cận và thử trong ứng dụng ghi chú.
- Đã nhận dạng nhưng chưa chèn: nếu được nhắc, chạm lại vào ô nhập ban đầu rồi chạm nút nổi, hoặc sao chép bản nháp.
- Tên riêng, kích thước và phiên bản: thêm từ gợi ý hoặc quy tắc theo ngữ cảnh; kiểm tra lại số và đơn vị vì bước chỉnh không thể khôi phục con số nghe sai.
- Nếu xử lý chậm hoặc không thay đổi, xem trạng thái và chẩn đoán trên máy. Không chia sẻ khóa, bản ghi âm hoặc nội dung trò chuyện.

## Nhật ký phát triển

| Mốc | Vấn đề và cách xử lý |
| --- | --- |
| 0.1.1 | Thêm nút nổi tùy chọn mà không thay bàn phím đang dùng. |
| 0.1.12 | Khi mất kết nối, bản chép lời có thể thiếu một đoạn. Tách việc thu âm khỏi truyền dữ liệu để gửi lại phần âm thanh còn trong bộ nhớ sau khi kết nối lại. |
| 0.1.13–0.1.17 | Chỉnh lại toàn bộ lượt đọc thay vì từng mẩu, thêm chẩn đoán trên máy, không ép thêm dấu chấm vào cụm từ ngắn và bảo toàn số, phiên bản cùng ý phủ định. |
| 0.1.18–0.1.23 | Thêm sửa thuật ngữ trên máy. Có trường hợp nhận dạng xong nhưng không chèn được sau khi bảng ghi âm đóng. Chẩn đoán cho thấy kết nối với ô nhập chưa được khôi phục. Bản 0.1.23 chỉ yêu cầu lấy lại tiêu điểm khi xác nhận đó là chính ô nhập trống ban đầu. |
| Bản công khai | Chuẩn bị mã nguồn sạch từ 0.1.23, không kèm cuộc trò chuyện phát triển, bản ghi âm hay nhật ký chẩn đoán gốc. |

## Ghi công và bảo trì

Tham khảo [Echo của thầy Fan (范老师)](https://github.com/robbin/echo) và lấy cảm hứng từ [Wispr Flow](https://wisprflow.ai/). Đây là dự án cá nhân, cập nhật theo thói quen sử dụng, nhu cầu và thời gian rảnh của tôi. Hoan nghênh phản hồi, nhưng không cam kết trả lời, sửa lỗi hoặc có lịch cập nhật cố định. Vui lòng không đăng khóa, bản ghi âm hay nội dung trò chuyện.

Giấy phép mã nguồn: [Apache 2.0](../LICENSE). [Bản nháp chủ đề ghim](DISCUSSION.md).

[DouVoice original UI/VI design kit](design/README.md).

Thu âm bằng micrô không cần khóa. Để nhận dạng trực tiếp, dùng khóa Alibaba Model Studio với `qwen3-asr-flash-realtime`. Để chỉnh văn bản, có thể dùng khóa OpenCode Go với `qwen3.8-flash` hoặc khóa DeepSeek với `deepseek-flash`. Xem địa chỉ và yêu cầu giao thức trong [hướng dẫn API](API-SETUP.md).

## Proxy và định tuyến theo ứng dụng

Nếu dùng proxy, hãy tạm tắt định tuyến theo ứng dụng khi thử làm mới danh sách mô hình hoặc chỉnh văn bản bằng AI. Đừng loại DouVoice khỏi proxy. Bạn có thể khôi phục quy tắc sau khi thử. DouVoice kết nối trực tiếp từ điện thoại đến nhà cung cấp đã chọn, không qua máy chủ trung chuyển của DouVoice.

## Ghi âm cục bộ và kích cỡ nút nổi

Chạm để nhập giọng nói, hoặc nhấn giữ 3 giây để ghi âm cục bộ. Dừng ghi rồi chọn lưu hoặc xóa. Bản ghi đã lưu có thể phát lại hoặc xuất; không tự động tải lên hay chuyển thành văn bản. Khóa máy hoặc rời thẻ ghi âm sẽ hủy bản chưa lưu. Từ phiên bản 0.1.34, dùng thanh trượt trong mục Giao diện và cử chỉ để chỉnh đường kính nút nổi từ 48 đến 76 dp. Kéo để xem trước và thả để lưu. Khi cập nhật, kích cỡ cũ vẫn được giữ lại.
