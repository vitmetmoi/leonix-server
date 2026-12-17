package com.example.myapp.features.sales;

import com.example.myapp.features.sales.dto.CreateSalesStoryboardRequest;
import com.example.myapp.features.sales.dto.SalesConceptDto;
import com.example.myapp.features.sales.dto.SalesSceneDto;
import com.example.myapp.features.sales.dto.SalesTvcSettingsDto;

import java.util.*;

/**
 * Prompt templates, 3-concept variants, Jenca-inspired TVC locks (Product / Identity / World / Voice),
 * and fallback storyboard synthesis for Video Bán Hàng AI (/studio/sales).
 */
public final class SalesPromptCatalog {

    public record TemplateSpec(
            String id,
            String title,
            String description,
            String arc,
            String cameraGrammar,
            String defaultWorld,
            List<BeatSpec> beats
    ) {}

    public record BeatSpec(
            String phase,
            String shotSize,
            String lens,
            String camera,
            String visual,
            String beatIntent,
            String defaultVoiceover
    ) {}

    private record VoiceProfile(
            String speakerId,
            String shortLabel,
            String toneLabel,
            String speakerIdentity,
            String voiceIdentity
    ) {}

    private static final Map<String, String> STYLE_DESCRIPTIONS = Map.of(
            "ugc-review", "UGC Review — Người thật cầm sản phẩm, hook trải nghiệm cá nhân gần gũi",
            "pov", "POV — Góc nhìn thứ nhất, chỉ tay thao tác sản phẩm chân thực",
            "unboxing", "Unboxing — Mở hộp, bóc seal, lộ dần sản phẩm",
            "demo", "Demo sản phẩm — Cận chi tiết, mỗi cảnh chứng minh một công dụng thật",
            "review-shop", "Review Shop — Chủ shop nói trực tiếp trước camera, giọng tự tin uy tín",
            "tiktok-shop-review", "TikTok Shop Review — Affiliate waist-up năng lượng cao, nhấn CTA giỏ góc trái"
    );

    private static final Map<String, VoiceProfile> VOICE_PROFILES = Map.of(
            "nu-mien-bac", new VoiceProfile(
                    "CHAR_VN_FEMALE_NORTH_01",
                    "Nữ miền Bắc — giọng truyền cảm, rõ chữ, tự nhiên",
                    "warm, clear Northern Vietnamese female voice",
                    "Vietnamese female, approx 24 years old",
                    "Warm mezzo-soprano, clear silky texture, moderate vocal weight, stable pitch, calm natural conversational delivery, neutral Northern Vietnamese accent, medium speaking speed, studio close-mic direct sound with zero room echo."
            ),
            "nu-mien-nam", new VoiceProfile(
                    "CHAR_VN_FEMALE_SOUTH_01",
                    "Nữ miền Nam — giọng trẻ trung, thân thiện, gần gũi",
                    "warm, bright Southern Vietnamese female voice",
                    "Vietnamese female, approx 23 years old",
                    "Bright friendly mezzo-soprano, expressive natural intonation, soft Southern Vietnamese accent, steady conversational pace, crisp studio close-mic direct sound with zero room echo."
            ),
            "nam-mien-bac", new VoiceProfile(
                    "CHAR_VN_MALE_NORTH_01",
                    "Nam miền Bắc — giọng đĩnh đạc, tin cậy",
                    "confident, calm Northern Vietnamese male voice",
                    "Vietnamese male, approx 28 years old",
                    "Warm baritone, assured steady timbre, crisp articulation, neutral Northern Vietnamese accent, measured trustworthy pace, studio close-mic direct sound with zero room echo."
            ),
            "nam-mien-nam", new VoiceProfile(
                    "CHAR_VN_MALE_SOUTH_01",
                    "Nam miền Nam — giọng năng động, hào hứng",
                    "energetic, friendly Southern Vietnamese male voice",
                    "Vietnamese male, approx 26 years old",
                    "Energetic clear tenor-baritone, upbeat authentic Southern Vietnamese accent, rhythmic commercial delivery, studio close-mic direct sound with zero room echo."
            )
    );

    private static final Map<String, TemplateSpec> TEMPLATES = buildTemplates();

    private SalesPromptCatalog() {
    }

    private static Map<String, TemplateSpec> buildTemplates() {
        Map<String, TemplateSpec> map = new LinkedHashMap<>();

        register(map, new TemplateSpec(
                "hook-sp-benefit-cta",
                "Hook → SP → Lợi ích → CTA",
                "Khung TVC 10s chuẩn performance — 1 lần gen multi-shot.",
                "Hook → proof → desire → CTA",
                "slow dolly-in across the clip",
                "warm marble bathroom, soft morning window light, commercial grade",
                List.of(
                        new BeatSpec("Hook", "close-up", "85mm feel", "slow dolly-in across the clip",
                                "extreme close-up texture or first glance at product catching light",
                                "Cận chi tiết bắt mắt — pattern interrupt 0–2s",
                                "Ai đang tìm giải pháp gọn nhẹ mỗi ngày thì đừng lướt qua nha."),
                        new BeatSpec("Sản phẩm", "medium", "50mm feel", "continue the same camera grammar",
                                "hero product centered, clean label area, slow reveal",
                                "Hero packshot rõ bao bì, label hướng máy",
                                "Đây là lựa chọn chuẩn chỉnh từ chất liệu tới hoàn thiện bên ngoài."),
                        new BeatSpec("Lợi ích", "wide", "35mm feel", "continue the same camera grammar",
                                "lifestyle use moment showing benefit clearly",
                                "Người dùng / kết quả cảm xúc sau khi dùng",
                                "Trải nghiệm thực tế rất mượt, dùng hằng ngày thấy khác biệt rõ."),
                        new BeatSpec("CTA", "close-up", "50mm feel", "static hero hold with a clean label area for the logo added in post",
                                "product hero hold, shallow DOF, no on-screen text",
                                "Giữ khung hero sạch cho logo / CTA overlay",
                                "Bấm giỏ hàng góc trái để xem chi tiết sản phẩm ngay nhé!")
                )
        ));

        register(map, new TemplateSpec(
                "ugc-review",
                "UGC Review thật",
                "Talking-head selfie — hook 3 giây đầu kiểu creator.",
                "Hook → try → proof → CTA",
                "natural handheld selfie framing with gentle micro-motion",
                "sunlit modern apartment bedroom, warm afternoon window daylight, realistic UGC grade",
                List.of(
                        new BeatSpec("Selfie Hook", "medium close-up", "35mm feel", "front handheld selfie eye-level",
                                "creator speaking directly to camera holding product beside face naturally",
                                "Hook 3 giây đầu kiểu creator tự nhiên",
                                "Thật sự phải quay ngay clip này chia sẻ với mọi người!"),
                        new BeatSpec("Mở & cầm thật", "close-up", "50mm feel", "natural handheld cut",
                                "creator turns product in hands showing true texture and silhouette",
                                "Cận tay cầm sản phẩm thật ngoài đời",
                                "Cầm thực tế bên ngoài hoàn thiện đẹp và chắc tay hơn mình nghĩ."),
                        new BeatSpec("Thử trực tiếp", "medium", "35mm feel", "gentle handheld follow",
                                "authentic everyday demonstration showing visible ease of use",
                                "Chứng minh công dụng nhanh gọn",
                                "Thao tác cực nhanh, dùng mỗi ngày rất tiện lợi luôn."),
                        new BeatSpec("Khuyên dùng", "medium close-up", "50mm feel", "clean lock with bottom-left clear",
                                "approving nod holding product neatly toward lens",
                                "Chốt khuyên dùng thật lòng",
                                "Mọi người bấm giỏ hàng bên dưới tham khảo thử nha!")
                )
        ));

        register(map, new TemplateSpec(
                "problem-solution",
                "Vấn đề → Giải pháp",
                "Pain point quen thuộc rồi mới lộ sản phẩm.",
                "Pain → reveal → solve → CTA",
                "eye-level narrative cut transitioning to crisp product reveal",
                "clean minimalist modern living desk, natural soft indoor key light",
                List.of(
                        new BeatSpec("Vấn đề", "medium", "35mm feel", "eye-level handheld",
                                "relatable everyday frustration moment before introducing the product",
                                "Đánh trúng nỗi đau quen thuộc ngay đầu clip",
                                "Ngày nào cũng loay hoay mất thời gian vì chuyện này đúng không?"),
                        new BeatSpec("Giải pháp", "close-up", "50mm feel", "smooth reveal tilt",
                                "hero product enters frame cleanly resolving the pain point",
                                "Xuất hiện sản phẩm giải quyết tức thì",
                                "Chuyển sang dùng món này một phát nhẹ đầu hẳn luôn."),
                        new BeatSpec("Hiệu quả", "medium", "50mm feel", "smooth push-in",
                                "clear demonstration of neat, effortless finished outcome",
                                "Khẳng định kết quả sau khi sử dụng",
                                "Mọi thứ gọn gàng và ổn định hơn hẳn chỉ sau vài giây."),
                        new BeatSpec("CTA", "close-up", "50mm feel", "clean static frame",
                                "hero product displayed beside tidy setup with clean label area",
                                "Khung chốt CTA rõ nét",
                                "Bấm vào giỏ hàng để xem chi tiết ngay hôm nay nhé!")
                )
        ));

        register(map, new TemplateSpec(
                "luxury-macro-hero",
                "Luxury Macro Hero",
                "Macro ngưng tụ / rim light — cảm giác agency beauty.",
                "Rim → texture → orbit → hero",
                "slow controlled 85mm macro glide and smooth studio orbital arc",
                "dark obsidian stone plinth, soft rim highlights, luxury beauty studio lighting",
                List.of(
                        new BeatSpec("Rim Light", "extreme close-up", "85mm macro", "slow macro glide",
                                "delicate rim light and fine mist gliding across product contour",
                                "Ánh sáng viền sang trọng chuẩn beauty agency",
                                "Tinh giản nhưng sang trọng ngay từ ánh nhìn đầu tiên."),
                        new BeatSpec("Texture", "macro", "85mm macro", "slow orbital pan",
                                "specular light sweeping across smooth metallic or glass surface finish",
                                "Cận chất liệu tinh xảo từng đường nét",
                                "Từng chi tiết hoàn thiện sắc sảo chuẩn studio cao cấp."),
                        new BeatSpec("Detail", "close-up", "50mm feel", "gentle push-in",
                                "angled three-quarter silhouette highlighting craftsmanship",
                                "Nhấn dáng sản phẩm ở góc 3/4 cao cấp",
                                "Cảm giác nâng tầm trải nghiệm mỗi ngày của riêng bạn."),
                        new BeatSpec("Hero Pose", "medium close-up", "50mm feel", "dramatic static lock",
                                "product centered upright on dark stone plinth with clean label zone",
                                "Chốt hero packshot đẳng cấp",
                                "Khám phá ngay sản phẩm chính hãng tại giỏ hàng.")
                )
        ));

        register(map, new TemplateSpec(
                "liquid-pour",
                "Đổ chất lỏng chậm",
                "Physics pour / splash — mạnh cho F&B và drink.",
                "Splash → close-up → pour → serve",
                "high-speed slow-motion glide around product",
                "bright airy kitchen studio counter, crisp backlit daylight",
                List.of(
                        new BeatSpec("Splash", "close-up", "85mm macro", "high-speed slow-mo push",
                                "crystal droplets or fine particles cascading cleanly beside product",
                                "Chuyển động chậm tạo cảm giác tươi mới",
                                "Tươi mới nguyên chất, nhìn thôi đã thấy mát lành rồi."),
                        new BeatSpec("Close-up", "macro", "85mm feel", "low-angle slow slide",
                                "fine cool mist drifting softly around upright product pack",
                                "Giữ trọn sự tinh khiết của bao bì",
                                "Giữ trọn hương vị tự nhiên trong từng chi tiết."),
                        new BeatSpec("Pour", "medium", "50mm feel", "smooth side tracking",
                                "smooth pouring action beside product showing appetizing texture",
                                "Thể hiện độ ngon và đậm đà thực tế",
                                "Pha chế hay dùng trực tiếp mỗi ngày đều tròn vị."),
                        new BeatSpec("Serving", "medium close-up", "50mm feel", "clean studio lock-off",
                                "product paired cleanly beside finished serving glass on counter",
                                "Khung chốt mời thưởng thức",
                                "Đặt ngay để thưởng thức chuẩn vị tại nhà nhé!")
                )
        ));

        register(map, new TemplateSpec(
                "unboxing-asmr",
                "Unboxing ASMR",
                "Mở hộp chậm, tay sạch — premium unbox.",
                "Unbox → tactile → detail → ready",
                "steady top-down 45-degree and close macro reveals",
                "warm oak wooden studio table, soft diffused daylight, calm tactile atmosphere",
                List.of(
                        new BeatSpec("Unbox", "medium", "35mm feel", "top-down 45-degree steady",
                                "clean hands lifting packaging lid smoothly in unhurried motion",
                                "Mở hộp gọn sạch tạo cảm giác cao cấp",
                                "Cùng mình khui hộp chậm rãi xem bên trong có gì nha."),
                        new BeatSpec("Tactile", "close-up", "50mm feel", "macro follow",
                                "hands lifting hero product cleanly out of inner tray",
                                "Cảm giác cầm nắm đầm tay ngay khi mở",
                                "Đóng gói chỉnh chu, lấy ra khỏi khay cực kỳ chắc tay."),
                        new BeatSpec("Showcase", "close-up", "85mm feel", "slow rotation",
                                "turning product gently under soft light revealing clean silhouette",
                                "Khoe bề mặt và phụ kiện đi kèm",
                                "Chất liệu mịn đẹp và phụ kiện đi kèm đầy đủ gọn gàng."),
                        new BeatSpec("Ready", "medium", "35mm feel", "soft pull-back",
                                "product and accessories neatly arranged on wooden desk",
                                "Khung tổng kết sẵn sàng sử dụng",
                                "Mở ra là sẵn sàng dùng ngay, tham khảo ở giỏ hàng nhé!")
                )
        ));

        register(map, new TemplateSpec(
                "before-after",
                "Before / After",
                "Cùng khung hình — chỉ đổi trạng thái (ổn định AI).",
                "Before → apply → shift → after",
                "locked tripod camera matching identical framing across shots",
                "bright neutral studio tabletop, consistent even softbox daylight",
                List.of(
                        new BeatSpec("Before", "medium", "50mm feel", "locked tripod static",
                                "fixed framing showing initial untreated everyday state",
                                "Góc máy cố định trạng thái ban đầu",
                                "Trước khi dùng nhìn tổng thể vẫn còn hơi thiếu điểm nhấn."),
                        new BeatSpec("Apply", "medium", "50mm feel", "locked tripod static",
                                "hands introduce and apply the hero product in the exact same position",
                                "Thao tác sử dụng mượt trên cùng khung",
                                "Chỉ cần vài bước thao tác đơn giản với sản phẩm này..."),
                        new BeatSpec("Transition", "close-up", "50mm feel", "locked tripod match-cut",
                                "clean tactile finish settling neatly into place",
                                "Khoảnh khắc chuyển trạng thái rõ ràng",
                                "Hiệu quả thể hiện lên rất đều và gọn mắt."),
                        new BeatSpec("After", "medium", "50mm feel", "locked tripod static",
                                "crisp upgraded final result beside hero product in identical framing",
                                "So sánh kết quả nổi bật cuối clip",
                                "Nhìn khác biệt sáng gọn hơn hẳn, xem ngay ở giỏ hàng nhé!")
                )
        ));

        register(map, new TemplateSpec(
                "tech-orbit",
                "Tech Orbit Reveal",
                "Orbit / turntable studio — gadget & sneaker.",
                "Silhouette → ports → finish → hero",
                "precision turntable 360-degree studio orbit",
                "matte slate dark tech studio plinth, subtle cool cyan rim light",
                List.of(
                        new BeatSpec("Silhouette", "close-up", "50mm feel", "turntable orbit start",
                                "rim light tracing sleek silhouette against matte dark studio backdrop",
                                "Hé lộ đường nét thiết kế hiện đại",
                                "Thiết kế tối giản tinh gọn đến từng đường cắt."),
                        new BeatSpec("Ports & Finish", "macro", "85mm feel", "smooth 360-degree arc",
                                "camera gliding across tactile controls and matte anodized surface",
                                "Cận cảnh nút bấm và bề mặt hoàn thiện",
                                "Chi tiết nút bấm và độ hoàn thiện bề mặt cực kỳ sắc nét."),
                        new BeatSpec("In Hand", "medium", "50mm feel", "controlled push-in",
                                "product showcased ergonomically in clean realistic hand hold",
                                "Cảm giác sử dụng thực tế gọn nhẹ",
                                "Cầm gọn nhẹ, kết nối và thao tác mượt mà cả ngày."),
                        new BeatSpec("Tech Hero", "medium close-up", "50mm feel", "center hero lock",
                                "front-facing hero lock highlighting clean product body",
                                "Chốt khung sản phẩm công nghệ chuẩn",
                                "Nâng cấp trải nghiệm mỗi ngày ngay trong giỏ hàng!")
                )
        ));

        register(map, new TemplateSpec(
                "lifestyle-brand",
                "Lifestyle thương hiệu",
                "Cảm xúc đời thường + SP xuất hiện tự nhiên.",
                "Morning → routine → feel → outro",
                "gentle handheld natural lifestyle follow",
                "warm sunlit Scandinavian apartment living room, sheer curtains, morning golden light",
                List.of(
                        new BeatSpec("Morning Vibe", "wide", "35mm feel", "gentle handheld pan",
                                "soft morning sunlight streaming across calm modern interior",
                                "Mở đầu cảm xúc đời thường thư thái",
                                "Bắt đầu ngày mới nhẹ nhàng cùng thói quen quen thuộc."),
                        new BeatSpec("In Use", "medium", "50mm feel", "medium follow",
                                "subject naturally incorporating the hero product into daily routine",
                                "Sản phẩm hòa quyện tự nhiên vào lối sống",
                                "Một điểm chạm nhỏ giúp cả ngày trở nên dễ chịu hơn."),
                        new BeatSpec("Close Moment", "close-up", "50mm feel", "soft push-in",
                                "calm smile and close tactile interaction with product",
                                "Truyền tải cảm giác hài lòng tinh tế",
                                "Chất lượng bền bỉ và tinh tế trong từng lần dùng."),
                        new BeatSpec("Sign-off", "medium", "50mm feel", "warm static fade",
                                "cozy sunlit tabletop vignette centered on the hero product",
                                "Khung kết thương hiệu ấm áp",
                                "Chọn sự chỉn chu cho từng khoảnh khắc mỗi ngày nhé!")
                )
        ));

        register(map, new TemplateSpec(
                "founder-story",
                "Founder kể chuyện",
                "Calm direct-to-camera — tin cậy thương hiệu.",
                "Origin → craft → test → promise",
                "calm direct-to-camera bust framing with authentic workshop inserts",
                "clean bright boutique workshop studio, warm natural architectural light",
                List.of(
                        new BeatSpec("Origin", "medium", "50mm feel", "steady medium bust",
                                "founder standing calmly in clean bright studio speaking directly to camera",
                                "Chia sẻ chân thành lý do tạo sản phẩm",
                                "Lý do tụi mình tạo ra dòng sản phẩm này rất đơn giản..."),
                        new BeatSpec("Craft", "close-up", "85mm feel", "steady insert cut",
                                "close inspection of authentic materials and clean packaging construction",
                                "Chứng minh sự kỹ lưỡng ở khâu hoàn thiện",
                                "Từng nguyên liệu và chi tiết đều được chọn lọc kỹ lưỡng."),
                        new BeatSpec("Real Test", "medium", "50mm feel", "smooth slow push",
                                "careful quality check holding the finished product clearly",
                                "Khẳng định tiêu chuẩn sử dụng lâu dài",
                                "Đảm bảo cảm giác dùng ổn định và bền đẹp theo thời gian."),
                        new BeatSpec("Promise", "medium close-up", "50mm feel", "static portrait lock",
                                "warm confident direct eye contact holding hero product cleanly",
                                "Lời cam kết thương hiệu uy tín",
                                "Mọi người trải nghiệm thử để cảm nhận sự khác biệt thật sự nhé!")
                )
        ));

        register(map, new TemplateSpec(
                "pov-tiktok-shop",
                "POV TikTok Shop",
                "Top-down tay unbox — không lộ mặt, thoại giỏ hàng.",
                "POV open → hands-on → cart CTA",
                "overhead first-person POV hands-only framing",
                "clean bright pastel desk mat, soft overhead ring daylight",
                List.of(
                        new BeatSpec("POV Open", "medium", "35mm feel", "overhead POV steady",
                                "first-person hands opening newly delivered parcel on clean desk",
                                "Mở đơn hàng mới giao chuẩn POV",
                                "Vừa nhận hàng nóng hổi trên tay, khui ngay cho mọi người coi!"),
                        new BeatSpec("Hands-on", "close-up", "50mm feel", "overhead closeup",
                                "hands rotating and testing product build and material up close",
                                "Kiểm tra cận chất liệu trực quan",
                                "Đóng gói cẩn thận, bề mặt mịn đẹp không một lỗi nhỏ."),
                        new BeatSpec("Feature", "close-up", "50mm feel", "overhead detail",
                                "hands demonstrating main daily function smoothly on tabletop",
                                "Thử nhanh công dụng chính",
                                "Thao tác gọn lẹ, dùng hằng ngày siêu tiện luôn."),
                        new BeatSpec("CTA Corner", "medium", "35mm feel", "overhead static lock",
                                "product placed high-center leaving bottom-left corner clear for cart",
                                "Chừa góc trái rõ ràng cho giỏ hàng TikTok",
                                "Link mình gắn ở góc trái màn hình, bấm xem ngay nha!")
                )
        ));

        register(map, new TemplateSpec(
                "tiktok-shop-review",
                "TikTok Shop Review",
                "Affiliate waist-up 15s — cảm thán + giá chia nhỏ + CTA giỏ góc trái.",
                "Reaction → value → cart CTA",
                "engaging waist-up eye-level affiliate framing",
                "tidy bright home studio background with soft rim backlight, clean lower-left corner",
                List.of(
                        new BeatSpec("Cảm thán", "waist-up", "35mm feel", "eye-level energetic push",
                                "affiliate creator waist-up holding hero product close with genuine excited expression",
                                "Mở đầu cảm thán thu hút 3 giây đầu",
                                "Trời ơi tìm mãi mới thấy món vừa đẹp vừa tiện cỡ này luôn á!"),
                        new BeatSpec("Chứng minh", "medium close-up", "50mm feel", "dynamic waist-up",
                                "demonstrating real product usage while keeping lower-left frame clear",
                                "Chứng minh công dụng thật trực diện",
                                "Cầm lên chắc tay, dùng mỗi ngày vừa gọn vừa tiết kiệm."),
                        new BeatSpec("Giá trị", "close-up", "50mm feel", "steady detail cut",
                                "showing clean packaging and everyday practicality clearly",
                                "Nhấn mạnh giá trị sử dụng lâu dài",
                                "Tính ra dùng hằng ngày cực kỳ kinh tế cho mọi người."),
                        new BeatSpec("CTA Giỏ hàng", "waist-up", "35mm feel", "clean lock-off",
                                "creator angling subtle gesture toward clean bottom-left shopping cart area",
                                "Chốt CTA hướng giỏ hàng góc trái",
                                "Mình gắn giỏ ngay góc trái, ai cần bấm đặt liền kẻo hết nhé!")
                )
        ));

        register(map, new TemplateSpec(
                "product-demo",
                "Demo công dụng",
                "Thao tác thật — chứng minh hiệu quả từng bước.",
                "Setup → test → proof → CTA",
                "clean studio angled demonstration framing",
                "clean neutral tabletop studio, crisp daylight key light",
                List.of(
                        new BeatSpec("Setup", "medium", "50mm feel", "clean studio angle",
                                "product placed neatly beside real-world test objects on clean surface",
                                "Chuẩn bị bối cảnh test thực tế",
                                "Cùng test thực tế khả năng hoạt động của sản phẩm này nhé."),
                        new BeatSpec("Action Test", "close-up", "50mm feel", "tight focus follow",
                                "clear step-by-step hands-on operation in crisp focus",
                                "Thao tác từng bước rõ ràng",
                                "Thao tác một chạm lên cực đều và phản hồi rất nhanh."),
                        new BeatSpec("Proof", "macro", "85mm feel", "macro hold",
                                "close-up comparison highlighting crisp visible result",
                                "Cận cảnh chứng minh hiệu quả",
                                "Hiệu quả thể hiện rõ nét ngay trước mắt luôn."),
                        new BeatSpec("Summary CTA", "medium", "50mm feel", "clean static lock",
                                "hero product standing cleanly beside tested setup",
                                "Chốt hiệu quả & CTA",
                                "Nhỏ gọn mà hiệu quả rõ ràng, bấm giỏ hàng xem thêm nha!")
                )
        ));

        register(map, new TemplateSpec(
                "showroom-tour",
                "Showroom cửa hàng",
                "KOL trải nghiệm không gian showroom sang.",
                "Arrival → inspect → try → outro",
                "smooth gimbal tracking through upscale retail showroom",
                "upscale minimalist boutique showroom, warm recessed architectural spotlights",
                List.of(
                        new BeatSpec("Arrival", "wide", "35mm feel", "smooth gimbal track",
                                "talent stepping into bright upscale boutique showroom toward display pedestal",
                                "Mở không gian showroom cao cấp",
                                "Hôm nay ghé trải nghiệm trực tiếp mẫu mới tại showroom."),
                        new BeatSpec("Inspection", "medium", "50mm feel", "medium tracking",
                                "talent picking up product under showroom spotlights inspecting silhouette",
                                "Ngắm chi tiết dưới ánh đèn thực tế",
                                "Cầm thực tế bên ngoài màu sắc và đường nét còn đẹp hơn hình."),
                        new BeatSpec("Close Detail", "close-up", "85mm feel", "slow orbital close",
                                "close angle showing clean finish and authentic materials",
                                "Cận chất lượng hoàn thiện tại quầy",
                                "Hoàn thiện chỉn chu từng góc cạnh chuẩn hàng tuyển."),
                        new BeatSpec("Outro", "medium", "50mm feel", "wide clean frame",
                                "hero product showcased cleanly on main pedestal with confident smile",
                                "Chốt showroom & đặt hàng online",
                                "Đặt online giao tận nơi cũng cực kỳ nhanh gọn nha!")
                )
        ));

        return Collections.unmodifiableMap(map);
    }

    private static void register(Map<String, TemplateSpec> map, TemplateSpec spec) {
        map.put(spec.id(), spec);
    }

    public static TemplateSpec resolveTemplate(String templateId) {
        String key = templateId != null ? templateId.trim() : "";
        return TEMPLATES.getOrDefault(key, TEMPLATES.get("hook-sp-benefit-cta"));
    }

    public static String resolveTemplateTitle(String templateId) {
        return resolveTemplate(templateId).title();
    }

    public static String resolveStyleLabel(String scriptStyle) {
        return STYLE_DESCRIPTIONS.getOrDefault(
                scriptStyle != null ? scriptStyle.trim() : "",
                STYLE_DESCRIPTIONS.get("ugc-review")
        );
    }

    public static String resolveVoiceLabel(String voiceId) {
        VoiceProfile p = VOICE_PROFILES.getOrDefault(
                voiceId != null ? voiceId.trim() : "",
                VOICE_PROFILES.get("nu-mien-bac")
        );
        return p.shortLabel();
    }

    public static VoiceProfile resolveVoiceProfile(String voiceId) {
        return VOICE_PROFILES.getOrDefault(
                voiceId != null ? voiceId.trim() : "",
                VOICE_PROFILES.get("nu-mien-bac")
        );
    }

    public static SalesTvcSettingsDto defaultTvcSettings(CreateSalesStoryboardRequest req) {
        String style = req != null && isNotBlank(req.getScriptStyle()) ? req.getScriptStyle().trim() : "ugc-review";
        TemplateSpec tpl = resolveTemplate(req != null ? req.getTemplateId() : null);
        String defaultChar = switch (style) {
            case "pov" -> "Clean hands and forearms, neutral neat sleeve, natural skin tone, no face distraction";
            case "review-shop" -> "Confident Vietnamese boutique owner, late 20s, neat smart-casual shirt, friendly expression";
            case "tiktok-shop-review" -> "Energetic Vietnamese creator, mid 20s, bright casual top, warm expressive smile";
            default -> "East Asian woman, late 20s, long dark hair, dewy skin, soft white blouse";
        };
        String product = req != null ? nonBlankOrDefault(req.getProductName(), "Featured commercial product") : "Featured commercial product";
        return SalesTvcSettingsDto.builder()
                .keepCharacterConsistent(true)
                .characterDesc(defaultChar)
                .worldDesc(tpl.defaultWorld())
                .productAnchor("upright, accurate geometry/materials/silhouette from the reference photo")
                .logoMode("preserve")
                .logoPosition("bottom-right")
                .logoWidthPct(16)
                .voiceBrief("Warm confident Vietnamese commercial VO, calm pace")
                .musicBrief("Clean commercial background groove")
                .ttsEnabled(false)
                .ttsProvider("leonix-free")
                .ttsLanguageCode("vi")
                .ttsSpeed(1.0)
                .ttsPitch(0.0)
                .ttsEmotion("None")
                .ctaText(resolveDefaultTvcCta(req, tpl))
                .exportAspectRatio(req != null ? nonBlankOrDefault(req.getAspectRatio(), "9:16") : "9:16")
                .allowTextOnVideo(false)
                .sequentialFrameChain(true)
                .burnSubtitles(false)
                .build();
    }

    public static SalesTvcSettingsDto mergeTvcDefaults(SalesTvcSettingsDto current, SalesStoryboard sb) {
        CreateSalesStoryboardRequest proxyReq = CreateSalesStoryboardRequest.builder()
                .productName(sb.getProductName())
                .scriptStyle(sb.getScriptStyle())
                .templateId(sb.getTemplateId())
                .aspectRatio(sb.getAspectRatio())
                .build();
        SalesTvcSettingsDto defaults = defaultTvcSettings(proxyReq);
        if (current == null) {
            return defaults;
        }
        if (current.getKeepCharacterConsistent() == null) current.setKeepCharacterConsistent(defaults.getKeepCharacterConsistent());
        if (!isNotBlank(current.getCharacterDesc())) current.setCharacterDesc(defaults.getCharacterDesc());
        if (!isNotBlank(current.getWorldDesc())) current.setWorldDesc(defaults.getWorldDesc());
        if (!isNotBlank(current.getProductAnchor())) current.setProductAnchor(defaults.getProductAnchor());
        if (!isNotBlank(current.getLogoMode())) current.setLogoMode(defaults.getLogoMode());
        if (!isNotBlank(current.getLogoPosition())) current.setLogoPosition(defaults.getLogoPosition());
        if (current.getLogoWidthPct() == null || current.getLogoWidthPct() < 5) current.setLogoWidthPct(defaults.getLogoWidthPct());
        if (!isNotBlank(current.getVoiceBrief())) current.setVoiceBrief(defaults.getVoiceBrief());
        if (current.getTtsEnabled() == null) current.setTtsEnabled(false);
        if (!isNotBlank(current.getTtsProvider())) current.setTtsProvider("leonix-free");
        if (!isNotBlank(current.getTtsLanguageCode())) current.setTtsLanguageCode("vi");
        if (current.getTtsSpeed() == null) current.setTtsSpeed(1.0);
        if (current.getTtsPitch() == null) current.setTtsPitch(0.0);
        if (!isNotBlank(current.getTtsEmotion())) current.setTtsEmotion("None");
        if (!isNotBlank(current.getCtaText())) current.setCtaText(defaults.getCtaText());
        if (!isNotBlank(current.getExportAspectRatio())) current.setExportAspectRatio(defaults.getExportAspectRatio());
        if (current.getAllowTextOnVideo() == null) current.setAllowTextOnVideo(false);
        if (current.getSequentialFrameChain() == null) current.setSequentialFrameChain(true);
        if (current.getBurnSubtitles() == null) current.setBurnSubtitles(false);
        return current;
    }

    public static String buildSystemPrompt() {
        return buildSystemPrompt(null);
    }

    public static String buildSystemPrompt(String extraDirective) {
        String base = """
                Bạn là Đạo diễn Video Marketing & Chuyên gia Kịch bản TVC TMĐT (TikTok Shop, Shopee Video, Reels).
                Hãy phân tích thông tin sản phẩm và trả về DUY NHẤT một JSON object hợp lệ (không bọc markdown ```):
                {
                  "hookHeadline": "Câu hook ngắn 6-12 từ thu hút trong 3 giây đầu",
                  "characterDesc": "Mô tả nhân vật bằng tiếng Anh ngắn gọn cố định ngoại hình/trang phục để giữ đồng nhất qua các cảnh",
                  "worldDesc": "Mô tả bối cảnh/ánh sáng bằng tiếng Anh ngắn gọn (palette + lighting + location family)",
                  "productAnchor": "1 câu tiếng Anh khóa hình dạng, chất liệu, màu sắc sản phẩm từ ảnh tham chiếu",
                  "scenes": [
                    {
                      "sceneNumber": 1,
                      "title": "Tên ngắn của cảnh",
                      "visualPrompt": "Prompt tiếng Anh chi tiết mô tả hành động, bố cục và chuyển động giữ nguyên ngoại hình sản phẩm từ ảnh tham chiếu, không vẽ chữ hoặc UI TikTok giả",
                      "voiceoverText": "Lời thoại tiếng Việt tự nhiên đúng phong cách & giọng đọc",
                      "onScreenText": "Text hiển thị ngắn 3-7 từ trên khung hình",
                      "cameraDirection": "Góc máy và chuyển động camera (ví dụ: Close-up 50mm slow push-in)",
                      "durationSeconds": 10
                    }
                  ]
                }
                QUY TẮC BẮT BUỘC:
                1. Nếu giá bán, giá gốc và lợi ích (USP) đều bị bỏ trống: TUYỆT ĐỐI KHÔNG tự bịa số liệu giá, phần trăm giảm giá, freeship hay lượt đánh giá.
                2. Trả về đúng số lượng phần tử trong mảng scenes bằng sceneCount được yêu cầu.
                3. Mỗi visualPrompt viết bằng tiếng Anh súc tích (35-70 từ), giàu tính điện ảnh, nhấn mạnh giữ đúng ngoại hình sản phẩm từ ảnh tham chiếu, tuyệt đối không vẽ giao diện TikTok hay chữ lỗi.
                4. Mỗi voiceoverText viết bằng tiếng Việt tự nhiên (1-3 câu ngắn), khớp thời lượng cảnh, không dùng ký tự markdown.
                5. Nếu người dùng cung cấp CTA chốt đơn, hãy đưa nguyên văn hoặc kết thúc lời thoại voiceover cuối cùng bằng câu CTA đó một cách tự nhiên.
                """;
        if (extraDirective == null || extraDirective.isBlank()) {
            return base;
        }
        return base + "\nCHỈ DẪN BỔ SUNG TỪ QUẢN TRỊ VIÊN:\n" + extraDirective.trim();
    }

    public static String buildUserPrompt(CreateSalesStoryboardRequest req, int targetSeconds) {
        StringBuilder sb = new StringBuilder();
        sb.append("Thông tin chiến dịch Video Bán Hàng:\n");
        sb.append("- Tên sản phẩm: ").append(nonBlankOrDefault(req.getProductName(), "Sản phẩm từ ảnh tham chiếu")).append("\n");
        if (req.getProductUrl() != null && !req.getProductUrl().isBlank()) {
            sb.append("- Link sản phẩm: ").append(req.getProductUrl().trim()).append("\n");
        }
        sb.append("- Số ảnh sản phẩm tham chiếu: ").append(req.getProductImages() != null ? req.getProductImages().size() : 0).append("\n");
        sb.append("- Số ảnh mẫu/bối cảnh kèm theo: ").append(req.getContextImages() != null ? req.getContextImages().size() : 0).append("\n");

        boolean hasSalesInfo = isNotBlank(req.getSellingPrice())
                || isNotBlank(req.getOriginalPrice())
                || isNotBlank(req.getUspText())
                || isNotBlank(req.getCtaText());
        if (hasSalesInfo) {
            if (isNotBlank(req.getSellingPrice())) {
                sb.append("- Giá bán hiện tại: ").append(req.getSellingPrice().trim()).append("đ\n");
            }
            if (isNotBlank(req.getOriginalPrice())) {
                sb.append("- Giá gốc trước ưu đãi: ").append(req.getOriginalPrice().trim()).append("đ\n");
            }
            if (isNotBlank(req.getUspText())) {
                sb.append("- Lợi ích chính (USP):\n").append(req.getUspText().trim()).append("\n");
            }
            if (isNotBlank(req.getCtaText())) {
                sb.append("- CTA chốt đơn mong muốn: ").append(req.getCtaText().trim()).append("\n");
            }
        } else {
            sb.append("- Thông tin bán hàng: Không cung cấp giá hoặc USP -> TUYỆT ĐỐI không nhắc giá, giảm giá, review ảo.\n");
        }

        TemplateSpec tpl = resolveTemplate(req.getTemplateId());
        sb.append("- Phong cách kịch bản: ").append(resolveStyleLabel(req.getScriptStyle())).append("\n");
        sb.append("- Mẫu khung cảnh (Template): ").append(tpl.title()).append("\n");
        if (isCtaTemplate(tpl)) {
            String hintCta = resolveAutoCta(req, tpl);
            sb.append("- Mẫu có nhịp CTA chốt đơn: tự động kết thúc lời thoại cuối bằng CTA chốt đơn tự nhiên");
            if (hintCta != null) {
                sb.append(" (vd: \"").append(hintCta).append("\")");
            }
            sb.append(".\n");
        }
        sb.append("- Số cảnh cần xuất (sceneCount): ").append(req.getSceneCount() != null ? req.getSceneCount() : 1).append("\n");
        sb.append("- Thời lượng mỗi cảnh: ").append(targetSeconds).append(" giây\n");
        sb.append("- Tỉ lệ khung hình: ").append(nonBlankOrDefault(req.getAspectRatio(), "9:16")).append("\n");
        sb.append("- Giọng đọc mong muốn: ").append(resolveVoiceLabel(req.getVoiceId())).append("\n");
        return sb.toString();
    }

    /**
     * Builds the 3 Step-1 Concept options (Primary Template, Product-First Variant, Fast Social Variant)
     * with exact Jenca-aligned multi-shot / scene prompts.
     */
    public static List<SalesConceptDto> buildConceptVariants(
            CreateSalesStoryboardRequest req,
            List<SalesSceneDto> baseScenes,
            SalesTvcSettingsDto tvcSettings,
            int perSceneSeconds,
            List<String> combinedRefs
    ) {
        TemplateSpec tpl = resolveTemplate(req.getTemplateId());
        String product = nonBlankOrDefault(req.getProductName(), "sản phẩm nổi bật");
        String style = nonBlankOrDefault(req.getScriptStyle(), "ugc-review");
        SalesTvcSettingsDto tvc = tvcSettings != null ? tvcSettings : defaultTvcSettings(req);

        List<SalesConceptDto> out = new ArrayList<>();

        // Concept 1: Primary Template (golden_hour, strict same world lock)
        List<SalesSceneDto> primaryScenes = applyConceptToScenes(
                baseScenes, req, tpl, product, style, tvc, perSceneSeconds, combinedRefs,
                "golden_hour", ""
        );
        out.add(SalesConceptDto.builder()
                .id("concept-primary")
                .title(tpl.title())
                .subtitle(tpl.description())
                .arc(tpl.arc())
                .lightingFamily("golden_hour")
                .environmentSuffix("")
                .beatCount(4)
                .conceptPromptPreview(primaryScenes.isEmpty() ? "" : primaryScenes.get(0).getVisualPrompt())
                .scenes(primaryScenes)
                .build());

        // Concept 2: Biến thể ưu tiên SP (golden_hour)
        boolean preserveLogoConcept = "preserve".equalsIgnoreCase(tvc.getLogoMode());
        String productFirstSuffix = preserveLogoConcept
                ? " Hero product locked, sharp product silhouette and surface details, no extra on-screen text."
                : " Hero product locked, clean unobstructed packaging label area reserved for a real logo in post, no on-screen text.";
        List<SalesSceneDto> productFirstScenes = applyConceptToScenes(
                baseScenes, req, tpl, product, style, tvc, perSceneSeconds, combinedRefs,
                "golden_hour", productFirstSuffix
        );
        out.add(SalesConceptDto.builder()
                .id("concept-product-first")
                .title("Biến thể ưu tiên SP")
                .subtitle("Cùng beat, bao bì rõ hơn mỗi cut")
                .arc("Hook → proof → CTA")
                .lightingFamily("golden_hour")
                .environmentSuffix(productFirstSuffix)
                .beatCount(4)
                .conceptPromptPreview(productFirstScenes.isEmpty() ? "" : productFirstScenes.get(0).getVisualPrompt())
                .scenes(productFirstScenes)
                .build());

        // Concept 3: Biến thể social nhanh (natural lighting, fast handheld social energy suffix)
        String socialFastSuffix = " Fast social energy, handheld feel.";
        List<SalesSceneDto> socialFastScenes = applyConceptToScenes(
                baseScenes, req, tpl, product, style, tvc, perSceneSeconds, combinedRefs,
                "natural", socialFastSuffix
        );
        out.add(SalesConceptDto.builder()
                .id("concept-social-fast")
                .title("Biến thể social nhanh")
                .subtitle("Handheld nhanh hơn trên cùng arc")
                .arc("Surprise → joy → share")
                .lightingFamily("natural")
                .environmentSuffix(socialFastSuffix)
                .beatCount(4)
                .conceptPromptPreview(socialFastScenes.isEmpty() ? "" : socialFastScenes.get(0).getVisualPrompt())
                .scenes(socialFastScenes)
                .build());

        return out;
    }

    public static List<SalesSceneDto> applyConceptToScenes(
            List<SalesSceneDto> sourceScenes,
            CreateSalesStoryboardRequest req,
            TemplateSpec tpl,
            String product,
            String style,
            SalesTvcSettingsDto tvc,
            int perSceneSeconds,
            List<String> combinedRefs,
            String lightingFamily,
            String environmentSuffix
    ) {
        List<SalesSceneDto> result = new ArrayList<>();
        int count = Math.max(1, sourceScenes.size());
        VoiceProfile voice = resolveVoiceProfile(req.getVoiceId());
        boolean singleMultiShot = count == 1;

        for (int i = 0; i < count; i++) {
            SalesSceneDto base = sourceScenes.get(i);
            String fullPrompt = buildConceptStructuredPrompt(
                    tpl,
                    product,
                    style,
                    tvc,
                    voice,
                    base,
                    i,
                    count,
                    perSceneSeconds,
                    lightingFamily,
                    environmentSuffix,
                    singleMultiShot
            );
            String stillPrompt = buildStillImagePrompt(
                    tpl,
                    product,
                    tvc,
                    base,
                    i,
                    lightingFamily,
                    environmentSuffix
            );

            result.add(SalesSceneDto.builder()
                    .sceneNumber(base.getSceneNumber() != null ? base.getSceneNumber() : (i + 1))
                    .title(base.getTitle())
                    .visualPrompt(fullPrompt)
                    .stillPrompt(stillPrompt)
                    .voiceoverText(base.getVoiceoverText())
                    .onScreenText(base.getOnScreenText())
                    .cameraDirection(base.getCameraDirection())
                    .durationSeconds(base.getDurationSeconds() != null ? base.getDurationSeconds() : perSceneSeconds)
                    .referenceImages(base.getReferenceImages() != null && !base.getReferenceImages().isEmpty()
                            ? new ArrayList<>(base.getReferenceImages())
                            : new ArrayList<>(combinedRefs))
                    .status("DRAFT")
                    .progress(0)
                    .approved(false)
                    .stillStatus("NONE")
                    .stillApproved(false)
                    .qaStatus("PENDING")
                    .build());
        }
        return result;
    }

    public static String buildConceptStructuredPrompt(
            TemplateSpec tpl,
            String product,
            String style,
            SalesTvcSettingsDto tvc,
            VoiceProfile voice,
            SalesSceneDto scene,
            int sceneIndex,
            int totalScenes,
            int perSceneSeconds,
            String lightingFamily,
            String environmentSuffix,
            boolean singleMultiShot
    ) {
        boolean preserveLogo = "preserve".equalsIgnoreCase(tvc.getLogoMode());
        boolean keepChar = !Boolean.FALSE.equals(tvc.getKeepCharacterConsistent());
        boolean allowText = Boolean.TRUE.equals(tvc.getAllowTextOnVideo());

        String identity = nonBlankOrDefault(tvc.getCharacterDesc(), "East Asian woman, late 20s, long dark hair, dewy skin, soft white blouse");
        String world = nonBlankOrDefault(tvc.getWorldDesc(), tpl.defaultWorld());
        String rawAnchor = nonBlankOrDefault(tvc.getProductAnchor(), "upright, accurate geometry/materials/silhouette from the reference photo")
                .replaceAll("[.;]+$", "")
                .trim();
        String cameraGrammar = tpl.cameraGrammar();

        StringBuilder sb = new StringBuilder();
        sb.append("PRODUCT REFERENCE LOCK — HIGHEST PRIORITY: The real product pack for \"")
                .append(product)
                .append("\", upright, accurate geometry/materials/silhouette from the reference photo");
        if (preserveLogo) {
            sb.append(". ");
        } else {
            sb.append(", front label area clean and unobstructed for a real logo composited in post, no drawn logo or wordmark. ");
        }
        sb.append(perSceneSeconds).append("-second premium TVC, ")
                .append(singleMultiShot ? "single generation with multi-shot cuts inside one clip." : ("scene " + (sceneIndex + 1) + " of " + totalScenes + " in a continuous campaign."));

        if (!preserveLogo) {
            sb.append(" PRODUCT LABEL — RESERVE CLEAN SPACE: never draw, invent, approximate, redraw or guess any brand logo, emblem, wordmark, monogram or brand lettering. Keep the product's front label area clean, flat, evenly lit, low-detail and free of text, so a real logo can be composited there in post.");
        }
        sb.append(" Match only the product's shape, proportions, colors and materials from the reference photo; ")
                .append(allowText
                        ? "keep typography crisp and minimal."
                        : "do not add any other captions, titles, subtitles, watermarks, price tags, UI labels or marketing copy anywhere in frame.");

        if (keepChar) {
            sb.append("\n\nIDENTITY LOCK (repeat the same physical attributes in every shot; never say \"the same person\"): ")
                    .append(identity);
        }
        sb.append("\n\nWORLD LOCK (one palette / lighting / location family): ").append(world);
        sb.append("\n\nIdea: ").append(product).append(" [").append(style).append("]");
        if (!rawAnchor.isBlank() && !rawAnchor.equalsIgnoreCase("upright, accurate geometry/materials/silhouette from the reference photo")) {
            sb.append(" — ").append(rawAnchor).append(".");
        }
        sb.append("\n\nPrimary camera grammar: ").append(cameraGrammar)
                .append(". Lighting family: ").append(lightingFamily)
                .append(" (do not jump neon→golden→volumetric). Style: commercial grade.");
        sb.append("\n\nCLEAN AD FOOTAGE ONLY: render a raw camera advertisement, never a TikTok or other social-media app screen. No TikTok logo or watermark, usernames, comments, chat bubbles, like/hearts, share/save/follow buttons, profile panels, notification badges, livestream overlays, or platform interface anywhere in frame.");

        String safeSuffix = environmentSuffix != null ? environmentSuffix : "";
        String constraintClause = preserveLogo
                ? "no extra on-screen text, stable product geometry, no deformation or flicker"
                : "clean unobstructed packaging label area reserved for a real logo in post, no on-screen text and no drawn logos, stable product geometry, no deformation or flicker";
        String packagingSentence = preserveLogo
                ? ""
                : " Product packaging keeps a clean, unobstructed front label area; do not draw any logo, wordmark or brand lettering.";

        String customAction = (scene.getVisualPrompt() != null
                && !scene.getVisualPrompt().isBlank()
                && !scene.getVisualPrompt().contains("PRODUCT REFERENCE LOCK"))
                ? stripLogoLanguageIfPreserve(scene.getVisualPrompt().trim().replaceAll("[.]+$", ""), preserveLogo)
                : null;

        if (singleMultiShot) {
            int[][] timings = computeShotTimings(perSceneSeconds, tpl.beats().size());
            for (int b = 0; b < tpl.beats().size(); b++) {
                BeatSpec beat = tpl.beats().get(b);
                String camDesc = stripLogoLanguageIfPreserve(beat.camera(), preserveLogo);
                String actionDesc = stripLogoLanguageIfPreserve(beat.visual(), preserveLogo);
                String beatIntent = stripLogoLanguageIfPreserve(beat.beatIntent(), preserveLogo);
                sb.append("\n\nShot ").append(b + 1)
                        .append(" (").append(timings[b][0]).append("s–").append(timings[b][1]).append("s, ")
                        .append(beat.phase()).append(", ")
                        .append(beat.shotSize()).append(", ")
                        .append(beat.lens()).append(", ")
                        .append(camDesc).append("): ")
                        .append(keepChar ? identity + ". " : "")
                        .append("Hero product — ").append(product).append(". ")
                        .append(actionDesc).append(". ")
                        .append("Constraints: ").append(constraintClause).append(". ")
                        .append("Environment: same world lock.").append(safeSuffix)
                        .append(" Beat intent: ").append(beatIntent).append(".")
                        .append(packagingSentence);
            }
        } else {
            BeatSpec beat = tpl.beats().get(Math.min(sceneIndex, tpl.beats().size() - 1));
            String rawCam = isNotBlank(scene.getCameraDirection()) ? scene.getCameraDirection() : beat.camera();
            String camDesc = stripLogoLanguageIfPreserve(rawCam, preserveLogo);
            String actionDesc = customAction != null ? customAction : stripLogoLanguageIfPreserve(beat.visual(), preserveLogo);
            String beatIntent = stripLogoLanguageIfPreserve(beat.beatIntent(), preserveLogo);
            sb.append("\n\nShot ").append(sceneIndex + 1)
                    .append(" (0s–").append(perSceneSeconds).append("s, ")
                    .append(beat.phase()).append(", ")
                    .append(beat.shotSize()).append(", ")
                    .append(beat.lens()).append(", ")
                    .append(camDesc).append("): ")
                    .append(keepChar ? identity + ". " : "")
                    .append("Hero product — ").append(product).append(". ")
                    .append(actionDesc).append(". ")
                    .append("Constraints: ").append(constraintClause).append(". ")
                    .append("Environment: same world lock.").append(safeSuffix)
                    .append(" Beat intent: ").append(beatIntent).append(".")
                    .append(packagingSentence);
        }

        sb.append("\n\nGlobal continuity: preserve product shape, ")
                .append(preserveLogo ? "colors, materials, and lead wardrobe across all shots. State only progresses (product opens / is used; never resets). Final " : "label-area placement, colors, materials, and lead wardrobe across all shots. State only progresses (product opens / is used; never resets). Final ")
                .append(Math.max(0, perSceneSeconds - 2)).append("–").append(perSceneSeconds)
                .append("s is a calm hold")
                .append(preserveLogo ? "" : " with a clean label area for the logo added in post")
                .append(allowText ? "." : " — no burned-in text.")
                .append(" Keep the product exactly as in the reference photos: same shape, proportions, colours and materials.");
        if (!preserveLogo) {
            sb.append(" Leave the front label area clean and unobstructed; do not draw any logo, wordmark, emblem or brand text — the real logo is added in post.");
        }

        String vo = nonBlankOrDefault(scene.getVoiceoverText(), "");
        if (!vo.isBlank()) {
            sb.append("\n\nNative dialogue / lip-sync: SPEAKER_ID ").append(voice.speakerId())
                    .append(". Same speaker, same pitch, same accent in every scene. Say: \"")
                    .append(vo)
                    .append("\" in a ").append(voice.toneLabel())
                    .append(". VOICE LOCK — DO NOT reinterpret: Speaker: ").append(voice.speakerIdentity())
                    .append(". Voice identity: ").append(voice.voiceIdentity())
                    .append(" This is the exact same speaker and voice identity used in every previous scene. Do not change vocal age, gender, accent, pitch range, timbre, vocal texture, or speaking rhythm. No dramatic pitch changes, no high-pitched screech.");
        }
        return sb.toString();
    }

    public static String buildStillImagePrompt(
            TemplateSpec tpl,
            String product,
            SalesTvcSettingsDto tvc,
            SalesSceneDto scene,
            int sceneIndex,
            String lightingFamily,
            String environmentSuffix
    ) {
        boolean preserveLogo = "preserve".equalsIgnoreCase(tvc.getLogoMode());
        boolean keepChar = !Boolean.FALSE.equals(tvc.getKeepCharacterConsistent());
        BeatSpec beat = tpl.beats().get(Math.min(sceneIndex, tpl.beats().size() - 1));
        String identity = nonBlankOrDefault(tvc.getCharacterDesc(), "East Asian woman, late 20s, long dark hair, dewy skin, soft white blouse");
        String world = nonBlankOrDefault(tvc.getWorldDesc(), tpl.defaultWorld());

        StringBuilder sb = new StringBuilder();
        sb.append("Commercial keyframe still for \"").append(product).append("\". ");
        sb.append(beat.shotSize()).append(", ").append(beat.lens()).append(". ");
        if (keepChar) {
            sb.append(identity).append(". ");
        }
        sb.append("Setting: ").append(world).append(". ");
        sb.append("Lighting family: ").append(lightingFamily).append(". ");
        sb.append("Action: ").append(stripLogoLanguageIfPreserve(beat.visual(), preserveLogo)).append(". ");
        if (!preserveLogo) {
            sb.append("Reserve clean unobstructed front label area on product pack, no drawn text or logos. ");
        }
        if (environmentSuffix != null && !environmentSuffix.isBlank()) {
            sb.append(environmentSuffix.trim()).append(" ");
        }
        sb.append("Clean raw commercial photography, zero UI overlays, zero watermarks, 4k photorealistic.");
        return sb.toString().trim();
    }

    private static int[][] computeShotTimings(int totalSec, int beatCount) {
        int safeTotal = Math.max(4, totalSec);
        int n = Math.max(1, beatCount);
        int[][] out = new int[n][2];
        if (n == 4 && safeTotal == 10) {
            return new int[][]{{0, 2}, {2, 5}, {5, 8}, {8, 10}};
        }
        if (n == 4 && safeTotal == 8) {
            return new int[][]{{0, 2}, {2, 4}, {4, 6}, {6, 8}};
        }
        int cursor = 0;
        for (int i = 0; i < n; i++) {
            int end = (i == n - 1) ? safeTotal : Math.max(cursor + 1, Math.round((float) ((i + 1) * safeTotal) / n));
            out[i][0] = cursor;
            out[i][1] = end;
            cursor = end;
        }
        return out;
    }

    public static List<SalesSceneDto> buildFallbackScenes(
            CreateSalesStoryboardRequest req,
            int sceneCount,
            int perSceneSeconds,
            List<String> combinedRefs
    ) {
        String product = nonBlankOrDefault(req.getProductName(), "sản phẩm nổi bật");
        TemplateSpec tpl = resolveTemplate(req.getTemplateId());
        String firstUsp = extractFirstLine(req.getUspText());
        String uspSummary = joinUspSentences(req.getUspText());
        String customCta = isNotBlank(req.getCtaText()) ? ensureSentenceEnds(req.getCtaText().trim()) : null;
        String autoCta = customCta != null ? customCta : resolveAutoCta(req, tpl);
        boolean hasPrice = isNotBlank(req.getSellingPrice());
        boolean hasExplicitCta = autoCta != null;

        List<SalesSceneDto> scenes = new ArrayList<>();
        if (sceneCount == 1) {
            StringBuilder vo = new StringBuilder();
            if (uspSummary != null && hasExplicitCta) {
                vo.append(uspSummary);
                if (hasPrice && !containsPriceMention(uspSummary) && !containsPriceMention(autoCta)) {
                    vo.append(" Giá chỉ ").append(req.getSellingPrice().trim()).append("đ.");
                }
                vo.append(" ").append(autoCta);
            } else {
                vo.append("Mọi người đang tìm ").append(product).append(" dùng hằng ngày thì xem hết clip này nha. ");
                if (firstUsp != null) {
                    vo.append("Điểm ăn tiền nhất là ").append(firstUsp).append(". ");
                }
                if (hasExplicitCta) {
                    if (hasPrice && !containsPriceMention(autoCta)) {
                        vo.append("Giá chỉ ").append(req.getSellingPrice().trim()).append("đ. ");
                    }
                    vo.append(autoCta);
                } else {
                    if (hasPrice) {
                        vo.append("Giá chỉ ").append(req.getSellingPrice().trim()).append("đ, ");
                    }
                    vo.append("bấm xem ngay ở giỏ hàng góc trái nhé!");
                }
            }

            String onScreen = hasExplicitCta && isCtaTemplate(tpl)
                    ? autoCta.replaceFirst("[.!?…]+$", "")
                    : (hasPrice ? product + " · " + req.getSellingPrice().trim() + "đ" : product);

            scenes.add(SalesSceneDto.builder()
                    .sceneNumber(1)
                    .title("Single " + perSceneSeconds + "s · " + tpl.title())
                    .visualPrompt(tpl.beats().get(0).visual() + "; " + tpl.beats().get(1).visual())
                    .voiceoverText(vo.toString())
                    .onScreenText(onScreen)
                    .cameraDirection(tpl.cameraGrammar())
                    .durationSeconds(perSceneSeconds)
                    .referenceImages(combinedRefs)
                    .status("DRAFT")
                    .progress(0)
                    .approved(false)
                    .stillStatus("NONE")
                    .stillApproved(false)
                    .qaStatus("PENDING")
                    .build());
            return scenes;
        }

        for (int i = 0; i < sceneCount; i++) {
            BeatSpec beat = tpl.beats().get(Math.min(i, tpl.beats().size() - 1));
            String vo = beat.defaultVoiceover();
            if (i == 1 && uspSummary != null) {
                vo = hasExplicitCta ? uspSummary : ("Điểm mình ưng nhất là " + firstUsp + ".");
            } else if (i == sceneCount - 1) {
                if (hasExplicitCta) {
                    vo = (hasPrice && !containsPriceMention(autoCta))
                            ? ("Hiện đang có mức giá " + req.getSellingPrice().trim() + "đ. " + autoCta)
                            : autoCta;
                } else if (hasPrice) {
                    vo = "Hiện đang có mức giá " + req.getSellingPrice().trim() + "đ, bấm đặt ngay kẻo lỡ nhé!";
                }
            }

            String sceneOnScreen = (i == sceneCount - 1 && hasExplicitCta)
                    ? autoCta.replaceFirst("[.!?…]+$", "")
                    : (i == sceneCount - 1 && hasPrice ? product + " · " + req.getSellingPrice().trim() + "đ" : beat.phase());

            scenes.add(SalesSceneDto.builder()
                    .sceneNumber(i + 1)
                    .title("Cảnh " + (i + 1) + " · " + beat.phase())
                    .visualPrompt(beat.visual())
                    .voiceoverText(vo)
                    .onScreenText(sceneOnScreen)
                    .cameraDirection(beat.camera())
                    .durationSeconds(perSceneSeconds)
                    .referenceImages(combinedRefs)
                    .status("DRAFT")
                    .progress(0)
                    .approved(false)
                    .stillStatus("NONE")
                    .stillApproved(false)
                    .qaStatus("PENDING")
                    .build());
        }
        return scenes;
    }

    public static String stripLogoLanguageIfPreserve(String raw, boolean preserveLogo) {
        if (!preserveLogo || raw == null || raw.isBlank()) {
            return raw;
        }
        String cleaned = raw
                .replace("PRODUCT LABEL — RESERVE CLEAN SPACE: never draw, invent, approximate, redraw or guess any brand logo, emblem, wordmark, monogram or brand lettering. Keep the product's front label area clean, flat, evenly lit, low-detail and free of text, so a real logo can be composited there in post.", "")
                .replace(", front label area clean and unobstructed for a real logo composited in post, no drawn logo or wordmark", "")
                .replace("Hero product locked, clean unobstructed packaging label area reserved for a real logo in post, no on-screen text.", "Hero product locked, sharp product silhouette and surface details, no extra on-screen text.")
                .replace("with a clean label area for the logo added in post", "")
                .replace("clean unobstructed packaging label area reserved for a real logo in post, no on-screen text and no drawn logos", "no extra on-screen text")
                .replace("clean unobstructed packaging label area reserved for a real logo in post, ", "")
                .replace("no drawn logos, ", "")
                .replace("Product packaging keeps a clean, unobstructed front label area; do not draw any logo, wordmark or brand lettering.", "")
                .replace("Leave the front label area clean and unobstructed; do not draw any logo, wordmark, emblem or brand text — the real logo is added in post.", "")
                .replace("Reserve clean unobstructed front label area on product pack, no drawn text or logos.", "")
                .replace("Giữ khung hero sạch cho logo / CTA overlay", "Khung hình chốt CTA cuối clip")
                .replace("Giữ khung hero sạch cho cảnh chốt CTA", "Khung hình chốt CTA cuối clip")
                .replace("cho logo / CTA overlay", "cho cảnh chốt CTA")
                .replace("Hero packshot rõ bao bì, label hướng máy", "Hero packshot rõ nét cận cảnh")
                .replace("beside tidy setup with clean label area", "beside tidy setup")
                .replace("with clean label area", "")
                .replace("with clean label zone", "")
                .replace(", clean label area,", ",")
                .replace("clean label area", "")
                .replace("label-area placement, ", "")
                .replaceAll(" +([,.)])", "$1")
                .replaceAll(" {2,}", " ")
                .replaceAll(" *\\n *", "\n")
                .trim();
        return cleaned.isBlank() ? "static hero hold" : cleaned;
    }

    private static String extractFirstLine(String text) {
        if (text == null || text.isBlank()) return null;
        for (String line : text.split("\\R")) {
            String trimmed = line.trim().replaceFirst("^[-*•]+\\s*", "");
            if (!trimmed.isBlank()) return trimmed;
        }
        return null;
    }

    private static String joinUspSentences(String text) {
        if (text == null || text.isBlank()) return null;
        StringBuilder out = new StringBuilder();
        for (String line : text.split("\\R")) {
            String cleaned = line.trim().replaceFirst("^[-*•]+\\s*", "");
            if (cleaned.isBlank()) continue;
            if (!out.isEmpty()) out.append(" ");
            out.append(ensureSentenceEnds(cleaned));
        }
        return out.isEmpty() ? null : out.toString();
    }

    private static String ensureSentenceEnds(String text) {
        String s = text.trim();
        if (s.isEmpty()) return s;
        char last = s.charAt(s.length() - 1);
        if (last == '.' || last == '!' || last == '?' || last == '…') {
            return s;
        }
        return s + ".";
    }

    private static String resolveDefaultTvcCta(CreateSalesStoryboardRequest req, TemplateSpec tpl) {
        if (req != null && isNotBlank(req.getCtaText())) {
            return req.getCtaText().trim();
        }
        if (req != null && isCtaTemplate(tpl) && isNotBlank(req.getSellingPrice())) {
            String auto = formatSpokenPriceCta(req.getSellingPrice());
            if (auto != null) return auto;
        }
        return "Mua ngay";
    }

    private static boolean isCtaTemplate(TemplateSpec tpl) {
        if (tpl == null) return false;
        if ("hook-sp-benefit-cta".equalsIgnoreCase(tpl.id())) return true;
        if (tpl.title() != null && tpl.title().toUpperCase(Locale.ROOT).contains("CTA")) return true;
        if (tpl.arc() != null && tpl.arc().toUpperCase(Locale.ROOT).contains("CTA")) return true;
        return tpl.beats() != null && !tpl.beats().isEmpty()
                && tpl.beats().get(tpl.beats().size() - 1).phase() != null
                && tpl.beats().get(tpl.beats().size() - 1).phase().toUpperCase(Locale.ROOT).contains("CTA");
    }

    private static String resolveAutoCta(CreateSalesStoryboardRequest req, TemplateSpec tpl) {
        if (req == null || !isCtaTemplate(tpl)) {
            return null;
        }
        if (isNotBlank(req.getSellingPrice())) {
            String spoken = formatSpokenPriceCta(req.getSellingPrice());
            if (spoken != null) return spoken;
        }
        return "Chốt ngay ở giỏ hàng góc trái hôm nay nhé!";
    }

    private static String formatSpokenPriceCta(String rawPrice) {
        if (!isNotBlank(rawPrice)) return null;
        String trimmed = rawPrice.trim();
        String digitsOnly = trimmed.replaceAll("[^0-9]", "");
        if (!digitsOnly.isEmpty()) {
            try {
                long amount = Long.parseLong(digitsOnly);
                if (amount >= 1_000_000L && amount % 1_000_000L == 0L) {
                    return "Chốt ngay, chỉ " + (amount / 1_000_000L) + " triệu.";
                }
                if (amount >= 1_000L && amount < 1_000_000L && amount % 1_000L == 0L) {
                    return "Chốt ngay, chỉ " + (amount / 1_000L) + " nghìn.";
                }
                if (amount > 0) {
                    return "Chốt ngay, chỉ " + trimmed + (trimmed.toLowerCase(Locale.ROOT).endsWith("đ") ? "." : "đ.");
                }
            } catch (NumberFormatException ignored) {
            }
        }
        return "Chốt ngay, chỉ " + ensureSentenceEnds(trimmed);
    }

    private static boolean containsPriceMention(String text) {
        if (text == null || text.isBlank()) return false;
        String lower = text.toLowerCase(Locale.ROOT);
        return lower.matches(".*\\d.*")
                && (lower.contains("nghìn") || lower.contains("ngàn") || lower.contains("k")
                || lower.contains("đ") || lower.contains("vnd") || lower.contains("triệu")
                || lower.contains("giá") || lower.contains("chỉ "));
    }

    private static boolean isNotBlank(String val) {
        return val != null && !val.isBlank();
    }

    private static String nonBlankOrDefault(String val, String fallback) {
        return isNotBlank(val) ? val.trim() : fallback;
    }
}
