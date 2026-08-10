package com.poi.service;

import com.poi.service.tuv.TuvFormulaProgressReporter;
import org.springframework.http.ResponseEntity;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

/**
 * T/U/V 列删除并重置公式服务
 *
 * 业务规则：
 * 删除 T 列（删除后 U->T，V->U）；删列前展开宽表共享公式，复制 T 公式到 U 后左移列。
 * 不在服务端 evaluate 或把公式格改成缓存数值。
 */
public interface TuvFormulaResetService {

    /**
     * 上传 Excel -> 处理并保存到数据库
     *
     * @param file Excel文件
     * @return 处理结果（包含 file_id）
     */
    Map<String, Object> calculateAndResetFormula(MultipartFile file) throws Exception;

    /**
     * 按工作表序号范围（1 起，包含首尾）处理；超出工作簿数量的部分自动忽略。
     *
     * @param startSheetNumber 起始工作表序号，从 1 开始
     * @param endSheetNumber 结束工作表序号，从 1 开始
     */
    Map<String, Object> calculateAndResetFormula(MultipartFile file, int startSheetNumber, int endSheetNumber) throws Exception;

    /**
     * 与 {@link #calculateAndResetFormula(MultipartFile, int, int)} 相同，可控制是否在<b>改表之前</b>将命中 sheet 的 T 列公式打印到标准输出。
     *
     * @param printTColumnFormulasBeforeProcess 为 true 时，在 {@code System.out} 逐行输出 {@code sheet=… (Excel行号, 公式)}
     */
    Map<String, Object> calculateAndResetFormula(
            MultipartFile file,
            int startSheetNumber,
            int endSheetNumber,
            boolean printTColumnFormulasBeforeProcess) throws Exception;

    /**
     * 从字节处理（异步任务用），带进度回调。
     *
     * @param printTColumnFormulasBeforeProcess 为 true 时，在改表前打印 T 列公式到标准输出
     */
    Map<String, Object> calculateAndResetFormula(
            byte[] bytes,
            String originalFilename,
            int startSheetNumber,
            int endSheetNumber,
            TuvFormulaProgressReporter progress,
            boolean printTColumnFormulasBeforeProcess) throws Exception;

    /**
     * 下载处理后的 Excel
     */
    ResponseEntity<byte[]> downloadFile(Integer fileId) throws Exception;

    /**
     * 下载空白结构模板（xlsx），列宽与表头行位置与处理逻辑一致，便于按规范填写后再上传处理。
     */
    ResponseEntity<byte[]> downloadAllocateTemplate() throws Exception;

    /**
     * 上传并覆盖保存 Allocate 全员公共模板（写入数据库 excel_files，分类 allocate_shared_template）。
     */
    void uploadAllocateSharedTemplate(MultipartFile file) throws Exception;

    /**
     * 当前公共模板元信息：hasTemplate、fileName、uploadTime（无二进制）
     */
    Map<String, Object> getAllocateSharedTemplateMeta() throws Exception;
}

