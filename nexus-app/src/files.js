export async function extractFile(file) {
  const ext=file.name.split(".").pop().toLowerCase();
  if(["txt","md","csv","json","html","xml","log"].includes(ext)) return await file.text();
  if(ext==="pdf") {
    const pdfjs=await import("pdfjs-dist");
    pdfjs.GlobalWorkerOptions.workerSrc=new URL("pdfjs-dist/build/pdf.worker.min.mjs",import.meta.url).toString();
    const pdf=await pdfjs.getDocument({data:await file.arrayBuffer()}).promise;
    let text="";
    for(let i=1;i<=pdf.numPages;i++){const page=await pdf.getPage(i);const c=await page.getTextContent();text+=c.items.map(x=>x.str).join(" ")+"\n";}
    return text;
  }
  if(ext==="docx") {
    const mammothModule=await import("mammoth");
    const mammoth=mammothModule.default || mammothModule;
    const result=await mammoth.extractRawText({arrayBuffer:await file.arrayBuffer()});
    return result.value;
  }
  throw new Error("Supported files: PDF, DOCX, TXT, MD, CSV, JSON.");
}
