/**
 * Hạ tầng dùng chung: cấu hình security, clock, problem details, hằng số profile và vai trò.
 * Module mở (OPEN): mọi module khác được dùng các package con mà không vi phạm ranh giới.
 */
@ApplicationModule(type = ApplicationModule.Type.OPEN)
package vn.edu.hcmut.tmc.shared;

import org.springframework.modulith.ApplicationModule;
