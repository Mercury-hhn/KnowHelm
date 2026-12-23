/**
 * PDF导出工具
 * 使用jsPDF生成PDF报表
 */
import { jsPDF } from "jspdf";

/**
 * 导出学生学习报告为PDF
 * @param {Object} studentData - 学生数据
 * @param {string} studentData.name - 学生姓名
 * @param {string} studentData.studentId - 学号
 * @param {Array} studentData.courses - 课程列表
 * @param {Object} studentData.stats - 统计数据
 */
export const exportStudentReportPdf = (studentData) => {
  const doc = new jsPDF();
  const pageWidth = doc.internal.pageSize.getWidth();

  // 标题
  doc.setFontSize(18);
  doc.setFont("helvetica", "bold");
  doc.text("Student Learning Report", pageWidth / 2, 20, { align: "center" });

  // 学生信息
  doc.setFontSize(12);
  doc.setFont("helvetica", "normal");
  let y = 40;

  doc.text(`Name: ${studentData.name || "N/A"}`, 20, y);
  y += 8;
  doc.text(`Student ID: ${studentData.studentId || "N/A"}`, 20, y);
  y += 8;
  doc.text(`Report Date: ${new Date().toLocaleDateString()}`, 20, y);
  y += 15;

  // 统计数据
  if (studentData.stats) {
    doc.setFont("helvetica", "bold");
    doc.text("Learning Statistics", 20, y);
    y += 8;

    doc.setFont("helvetica", "normal");
    const stats = studentData.stats;
    doc.text(`Total Courses: ${stats.totalCourses || 0}`, 25, y);
    y += 6;
    doc.text(`Completed: ${stats.completed || 0}`, 25, y);
    y += 6;
    doc.text(`In Progress: ${stats.inProgress || 0}`, 25, y);
    y += 6;
    doc.text(`Average Progress: ${stats.avgProgress || 0}%`, 25, y);
    y += 6;
    doc.text(`Total Study Time: ${stats.totalMinutes || 0} minutes`, 25, y);
    y += 15;
  }

  // 课程列表
  if (studentData.courses?.length) {
    doc.setFont("helvetica", "bold");
    doc.text("Course Details", 20, y);
    y += 8;

    doc.setFont("helvetica", "normal");
    studentData.courses.forEach((course, index) => {
      if (y > 270) {
        doc.addPage();
        y = 20;
      }
      doc.text(`${index + 1}. ${course.name || "Unknown Course"}`, 25, y);
      y += 5;
      doc.setFontSize(10);
      doc.text(
        `   Progress: ${course.progress || 0}% | Score: ${course.score || "--"}`,
        25,
        y,
      );
      doc.setFontSize(12);
      y += 8;
    });
  }

  // 页脚
  const pageCount = doc.getNumberOfPages();
  for (let i = 1; i <= pageCount; i++) {
    doc.setPage(i);
    doc.setFontSize(8);
    doc.text(
      `Page ${i} of ${pageCount}`,
      pageWidth / 2,
      doc.internal.pageSize.getHeight() - 10,
      { align: "center" },
    );
  }

  const filename = `student_report_${studentData.studentId || "unknown"}_${Date.now()}.pdf`;
  doc.save(filename);
  return filename;
};

/**
 * 导出教师课程报告为PDF
 * @param {Object} courseData - 课程数据
 */
export const exportCourseReportPdf = (courseData) => {
  const doc = new jsPDF();
  const pageWidth = doc.internal.pageSize.getWidth();

  // 标题
  doc.setFontSize(18);
  doc.setFont("helvetica", "bold");
  doc.text("Course Teaching Report", pageWidth / 2, 20, { align: "center" });

  // 课程信息
  doc.setFontSize(12);
  doc.setFont("helvetica", "normal");
  let y = 40;

  doc.text(`Course: ${courseData.name || "N/A"}`, 20, y);
  y += 8;
  doc.text(`Teacher: ${courseData.teacher || "N/A"}`, 20, y);
  y += 8;
  doc.text(`Report Date: ${new Date().toLocaleDateString()}`, 20, y);
  y += 15;

  // 课程统计
  if (courseData.stats) {
    doc.setFont("helvetica", "bold");
    doc.text("Course Statistics", 20, y);
    y += 8;

    doc.setFont("helvetica", "normal");
    const stats = courseData.stats;
    doc.text(`Total Students: ${stats.totalStudents || 0}`, 25, y);
    y += 6;
    doc.text(`Active Students: ${stats.activeStudents || 0}`, 25, y);
    y += 6;
    doc.text(`Average Progress: ${stats.avgProgress || 0}%`, 25, y);
    y += 6;
    doc.text(`Completion Rate: ${stats.completionRate || 0}%`, 25, y);
    y += 6;
    doc.text(`Average Score: ${stats.avgScore || 0}`, 25, y);
    y += 15;
  }

  // 章节分析
  if (courseData.sections?.length) {
    doc.setFont("helvetica", "bold");
    doc.text("Section Analysis", 20, y);
    y += 8;

    doc.setFont("helvetica", "normal");
    courseData.sections.forEach((section, index) => {
      if (y > 270) {
        doc.addPage();
        y = 20;
      }
      doc.text(
        `${index + 1}. ${section.title || "Section " + (index + 1)}`,
        25,
        y,
      );
      y += 5;
      doc.setFontSize(10);
      doc.text(
        `   Completion: ${section.completion || 0}% | Avg Time: ${section.avgTime || 0} min`,
        25,
        y,
      );
      doc.setFontSize(12);
      y += 8;
    });
  }

  // 页脚
  addPageFooter(doc);

  const filename = `course_report_${courseData.id || "unknown"}_${Date.now()}.pdf`;
  doc.save(filename);
  return filename;
};

/**
 * 导出分析仪表板为PDF
 * @param {Object} analyticsData - 分析数据
 */
export const exportAnalyticsPdf = (analyticsData) => {
  const doc = new jsPDF();
  const pageWidth = doc.internal.pageSize.getWidth();

  // 标题
  doc.setFontSize(18);
  doc.setFont("helvetica", "bold");
  doc.text("Analytics Dashboard Report", pageWidth / 2, 20, {
    align: "center",
  });

  let y = 40;
  doc.setFontSize(10);
  doc.setFont("helvetica", "normal");
  doc.text(`Generated: ${new Date().toLocaleString()}`, 20, y);
  y += 15;

  // 概览数据
  if (analyticsData.overview) {
    doc.setFontSize(14);
    doc.setFont("helvetica", "bold");
    doc.text("Overview", 20, y);
    y += 10;

    doc.setFontSize(11);
    doc.setFont("helvetica", "normal");
    const ov = analyticsData.overview;

    const overviewItems = [
      ["Total Students", ov.totalStudents],
      ["Active Students", ov.activeStudents],
      ["Total Courses", ov.totalCourses],
      ["Total Study Hours", ov.totalHours],
      ["Average Completion", `${ov.avgCompletion}%`],
    ];

    overviewItems.forEach(([label, value]) => {
      doc.text(`${label}: ${value || "N/A"}`, 25, y);
      y += 7;
    });
    y += 10;
  }

  // 趋势数据
  if (analyticsData.trends?.length) {
    if (y > 200) {
      doc.addPage();
      y = 20;
    }

    doc.setFontSize(14);
    doc.setFont("helvetica", "bold");
    doc.text("Weekly Trends", 20, y);
    y += 10;

    doc.setFontSize(10);
    doc.setFont("helvetica", "normal");

    // 表头
    doc.text("Date", 25, y);
    doc.text("Active", 70, y);
    doc.text("New", 100, y);
    doc.text("Hours", 130, y);
    y += 6;

    // 分隔线
    doc.line(25, y, 160, y);
    y += 4;

    analyticsData.trends.slice(0, 10).forEach((trend) => {
      doc.text(trend.date || "", 25, y);
      doc.text(String(trend.activeUsers || 0), 70, y);
      doc.text(String(trend.newUsers || 0), 100, y);
      doc.text(String(trend.hours || 0), 130, y);
      y += 6;
    });
  }

  addPageFooter(doc);

  const filename = `analytics_report_${Date.now()}.pdf`;
  doc.save(filename);
  return filename;
};

/**
 * 添加页脚
 */
function addPageFooter(doc) {
  const pageCount = doc.getNumberOfPages();
  const pageWidth = doc.internal.pageSize.getWidth();
  const pageHeight = doc.internal.pageSize.getHeight();

  for (let i = 1; i <= pageCount; i++) {
    doc.setPage(i);
    doc.setFontSize(8);
    doc.setFont("helvetica", "normal");
    doc.text(
      `Page ${i} of ${pageCount} | Generated by Zhihang Academy`,
      pageWidth / 2,
      pageHeight - 10,
      { align: "center" },
    );
  }
}

export default {
  exportStudentReportPdf,
  exportCourseReportPdf,
  exportAnalyticsPdf,
};
